package io.github.mojtaba98mz.ledger.api;

import java.math.BigDecimal;

import io.github.mojtaba98mz.ledger.account.Asset;

public record BalanceResponse(Asset asset, BigDecimal balance) {
}
