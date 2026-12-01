package io.github.mojtaba98mz.ledger.api;

import java.math.BigDecimal;

import io.github.mojtaba98mz.ledger.trade.TradeSide;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record TradeRequest(
        @NotNull TradeSide side,
        @NotNull @DecimalMin("0.0001") @Digits(integer = 10, fraction = 4) BigDecimal grams,
        @NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal pricePerGram) {
}
