package io.github.mojtaba98mz.ledger.trade;

import java.math.BigDecimal;

public record DepositCommand(String idempotencyKey, String customerId, BigDecimal amountEur) {

    String fingerprint() {
        return RequestFingerprint.of("DEPOSIT", customerId, amountEur);
    }
}
