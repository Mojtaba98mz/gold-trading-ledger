package io.github.mojtaba98mz.ledger.trade;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Payloads written to the outbox and published to Kafka. */
public final class LedgerEvents {

    private LedgerEvents() {
    }

    public record FundsDeposited(UUID transactionId, String customerId, BigDecimal amountEur, Instant occurredAt) {
    }

    public record GoldTraded(UUID transactionId, String customerId, TradeSide side, BigDecimal grams,
                             BigDecimal pricePerGram, BigDecimal totalEur, Instant occurredAt) {
    }
}
