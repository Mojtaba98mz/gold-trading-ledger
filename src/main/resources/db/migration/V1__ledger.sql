CREATE TABLE accounts
(
    id       UUID PRIMARY KEY,
    owner_id VARCHAR(64)    NOT NULL,
    asset    VARCHAR(8)     NOT NULL CHECK (asset IN ('EUR', 'XAU')),
    type     VARCHAR(16)    NOT NULL CHECK (type IN ('CUSTOMER', 'HOUSE')),
    balance  NUMERIC(24, 8) NOT NULL DEFAULT 0,
    CONSTRAINT uq_accounts_owner_asset UNIQUE (owner_id, asset),
    -- Last line of defence: even a buggy code path cannot overdraw a customer.
    CONSTRAINT ck_accounts_customer_non_negative CHECK (type <> 'CUSTOMER' OR balance >= 0)
);

CREATE TABLE ledger_transactions
(
    id              UUID PRIMARY KEY,
    idempotency_key VARCHAR(255) NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    type            VARCHAR(16)  NOT NULL CHECK (type IN ('DEPOSIT', 'BUY', 'SELL')),
    created_at      TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_ledger_transactions_idempotency_key UNIQUE (idempotency_key)
);

-- Append-only. Balances are a cache of SUM(amount) per account; postings are the source of truth.
CREATE TABLE postings
(
    id             UUID PRIMARY KEY,
    transaction_id UUID           NOT NULL REFERENCES ledger_transactions (id),
    account_id     UUID           NOT NULL REFERENCES accounts (id),
    asset          VARCHAR(8)     NOT NULL,
    amount         NUMERIC(24, 8) NOT NULL CHECK (amount <> 0)
);
CREATE INDEX ix_postings_account_id ON postings (account_id);
CREATE INDEX ix_postings_transaction_id ON postings (transaction_id);

CREATE TABLE outbox_events
(
    id             UUID PRIMARY KEY,
    aggregate_id   VARCHAR(64)  NOT NULL,
    event_type     VARCHAR(64)  NOT NULL,
    payload        TEXT         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    published_at   TIMESTAMPTZ
);
-- Only unpublished rows are ever scanned, so the index stays small however long the table grows.
CREATE INDEX ix_outbox_events_unpublished ON outbox_events (created_at) WHERE published_at IS NULL;

-- The platform's own books. They take the other side of every customer trade and may go negative.
INSERT INTO accounts (id, owner_id, asset, type, balance)
VALUES ('00000000-0000-0000-0000-00000000e0e0', 'HOUSE', 'EUR', 'HOUSE', 0),
       ('00000000-0000-0000-0000-00000000a0a0', 'HOUSE', 'XAU', 'HOUSE', 0);
