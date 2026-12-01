# gold-trading-ledger

[![CI](https://github.com/Mojtaba98mz/gold-trading-ledger/actions/workflows/ci.yml/badge.svg)](https://github.com/Mojtaba98mz/gold-trading-ledger/actions/workflows/ci.yml)

A **double-entry ledger** for buying and selling gold, with a **transactional outbox** that publishes every
committed change to Kafka — and nothing that was rolled back.

Java 21 · Spring Boot 3.5 · Spring Data JPA / Hibernate · PostgreSQL · Kafka · Flyway · Testcontainers

## The model

Every change is a **ledger transaction**: a set of postings that sum to zero per asset. Value moves between
accounts; it is never created or destroyed.

A customer buying 2 g of gold at €80/g:

| Account | Asset | Posting |
|---|---|---|
| customer | EUR | −160.00 |
| house | EUR | +160.00 |
| house | XAU | −2.0000 |
| customer | XAU | +2.0000 |

Postings are append-only and are the source of truth. `accounts.balance` is a cache of their sum,
updated in the same database transaction — and the tests check after **every** test that the two still agree.

## Design decisions

### Balances: a guarded atomic UPDATE, not optimistic locking

```sql
UPDATE accounts SET balance = balance + :delta
 WHERE id = :id AND (type = 'HOUSE' OR balance + :delta >= 0)
```

The obvious JPA approach — load the account, check, modify, save with `@Version` — fails badly here:
the **house accounts take part in every trade**. Under load, almost every transaction would lose the version race on
them and retry, and retries multiply the contention. The guarded UPDATE lets the database do the read-modify-write:
concurrent trades **queue** on the row lock instead of failing, the overdraft check and the write are one atomic
step, and there is no retry loop at all. A `CHECK` constraint backs it up at the schema level.

### No deadlocks: one global lock order

Postings are applied sorted by account id, so two transactions that touch the same accounts always lock them in
the same order and can never wait on each other in a cycle.

### Idempotency: claim the key first

The transaction header is inserted and flushed **before** any balance moves. A concurrent retry with the same
`Idempotency-Key` blocks on the unique index, fails once the original commits, and returns the original result.
The same key with a different request is rejected with `422`.

### Events: transactional outbox

Publishing to Kafka from inside the business transaction is a dual write: the database can commit while the broker
call fails (event lost), or the broker can accept an event for a transaction that then rolls back.
Here the event is a row in `outbox_events`, written in the **same** transaction as the postings — it exists if and
only if the change exists.

`OutboxRelay` then publishes it:

- `SELECT ... FOR UPDATE SKIP LOCKED` — every instance can run the relay; each claims a disjoint batch.
- A row is marked published only after the broker acknowledged it (`acks=all`).
- Delivery is therefore **at-least-once**; each record carries an `event-id` header for consumers to deduplicate.
- Records are keyed by customer, so one customer's events stay in order on one partition.

```mermaid
sequenceDiagram
    participant API
    participant DB as PostgreSQL
    participant Relay as OutboxRelay
    participant K as Kafka
    API->>DB: BEGIN
    API->>DB: INSERT ledger_transaction + postings (claims idempotency key)
    API->>DB: UPDATE accounts ... guarded, in account-id order
    API->>DB: INSERT outbox_event
    API->>DB: COMMIT
    loop every 500 ms, on every instance
        Relay->>DB: SELECT ... FOR UPDATE SKIP LOCKED
        Relay->>K: send(key = customer, header event-id)
        K-->>Relay: ack
        Relay->>DB: UPDATE published_at
    end
```

## Tests

PostgreSQL and Kafka run in Testcontainers. After every test, two ledger-wide invariants are asserted:
every asset sums to zero, and every balance equals the sum of its postings.

| Test | Proves |
|---|---|
| `concurrentBuysNeverOverdrawTheCustomer` | 20 simultaneous €100 buys against €1,000 → exactly 10 fill, balance ends at 0 |
| `concurrentRetriesOfOneTradeMoveMoneyOnce` | 10 simultaneous retries of one trade → one ledger transaction |
| `buyWithoutEnoughMoneyIsRejectedAndLeavesNoTrace` | A rejected trade leaves no postings, no balance change and no outbox event |
| `customerCannotSellGoldTheyDoNotOwn` | The guard applies to every asset, not just money |
| `committedChangesArePublishedInOrderWithAnEventId` | Events reach Kafka in commit order, with dedup headers, and are marked published |

## API

```bash
docker compose up -d && mvn spring-boot:run

curl -X POST localhost:8080/api/v1/customers/alice/deposits \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: dep-1' \
  -d '{"amountEur": 1000.00}'

curl -X POST localhost:8080/api/v1/customers/alice/trades \
  -H 'Content-Type: application/json' -H 'Idempotency-Key: trade-1' \
  -d '{"side": "BUY", "grams": 2.5, "pricePerGram": 80.00}'

curl localhost:8080/api/v1/customers/alice/balances
```

## What I would add next

- A consumer-side `processed_events` table to show the deduplication half of at-least-once delivery.
- Outbox cleanup (partition or delete published rows after a retention period).
- Sharded house accounts if a single house row ever becomes the throughput limit.

---

**Mojtaba Zamandi** — Senior Java Backend Engineer · [LinkedIn](https://www.linkedin.com/in/mojtaba-zamandi)
