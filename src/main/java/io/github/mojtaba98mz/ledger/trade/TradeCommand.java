package io.github.mojtaba98mz.ledger.trade;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * @param grams        amount of gold, up to 4 decimals
 * @param pricePerGram EUR per gram, as quoted to the customer
 */
public record TradeCommand(String idempotencyKey, String customerId, TradeSide side, BigDecimal grams,
                           BigDecimal pricePerGram) {

    /** EUR value of the trade, rounded once, half-even, to cents. */
    public BigDecimal total() {
        return grams.multiply(pricePerGram).setScale(2, RoundingMode.HALF_EVEN);
    }

    String fingerprint() {
        return RequestFingerprint.of("TRADE", customerId, side.name(), grams, pricePerGram);
    }
}
