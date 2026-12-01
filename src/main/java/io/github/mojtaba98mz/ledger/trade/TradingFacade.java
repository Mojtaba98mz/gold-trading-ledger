package io.github.mojtaba98mz.ledger.trade;

import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Idempotency around {@link LedgerService}: a retried request returns the original result instead of
 * moving money twice, including when the retry races the original request.
 */
@Service
public class TradingFacade {

    private final LedgerService ledger;
    private final LedgerTransactionRepository transactions;

    public TradingFacade(LedgerService ledger, LedgerTransactionRepository transactions) {
        this.ledger = ledger;
        this.transactions = transactions;
    }

    public LedgerResult deposit(DepositCommand command) {
        return idempotently(command.idempotencyKey(), command.fingerprint(), () -> ledger.deposit(command));
    }

    public LedgerResult trade(TradeCommand command) {
        return idempotently(command.idempotencyKey(), command.fingerprint(), () -> ledger.trade(command));
    }

    private LedgerResult idempotently(String key, String fingerprint, Supplier<LedgerResult> action) {
        Optional<LedgerResult> earlier = replay(key, fingerprint);
        if (earlier.isPresent()) {
            return earlier.get();
        }
        try {
            return action.get();
        } catch (DataIntegrityViolationException e) {
            // A concurrent request with the same key committed first; our transaction has been rolled back.
            return replay(key, fingerprint).orElseThrow(() -> e);
        }
    }

    private Optional<LedgerResult> replay(String key, String fingerprint) {
        return transactions.findByIdempotencyKey(key).map(tx -> {
            if (!tx.getRequestHash().equals(fingerprint)) {
                throw new IdempotencyKeyReuseException(key);
            }
            return new LedgerResult(tx.getId(), tx.getType(), false);
        });
    }
}
