package io.github.mojtaba98mz.ledger.trade;

import java.util.UUID;

/** @param created {@code false} when the request was a replay of an earlier one with the same key */
public record LedgerResult(UUID transactionId, TransactionType type, boolean created) {
}
