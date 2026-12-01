package io.github.mojtaba98mz.ledger.trade;

import static io.github.mojtaba98mz.ledger.account.Asset.EUR;
import static io.github.mojtaba98mz.ledger.account.Asset.XAU;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Comparator;
import java.util.UUID;

import io.github.mojtaba98mz.ledger.account.AccountRepository;
import io.github.mojtaba98mz.ledger.account.Asset;
import io.github.mojtaba98mz.ledger.outbox.OutboxWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes balanced ledger transactions. Everything in one method happens in one database transaction:
 * the postings, the balance updates and the outbox event either all commit or none do.
 */
@Service
public class LedgerService {

    private final AccountRepository accounts;
    private final LedgerTransactionRepository transactions;
    private final OutboxWriter outbox;
    private final Clock clock;

    public LedgerService(AccountRepository accounts, LedgerTransactionRepository transactions, OutboxWriter outbox,
                         Clock clock) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public LedgerResult deposit(DepositCommand command) {
        accounts.ensureCustomerAccounts(command.customerId());
        UUID customerEur = accountId(command.customerId(), EUR);
        UUID houseEur = accountId(AccountRepository.HOUSE, EUR);

        LedgerTransaction tx = new LedgerTransaction(command.idempotencyKey(), command.fingerprint(),
                TransactionType.DEPOSIT, clock.instant())
                .post(customerEur, EUR, command.amountEur())
                .post(houseEur, EUR, command.amountEur().negate());

        commit(tx, command.customerId());
        outbox.append(command.customerId(), "FundsDeposited", new LedgerEvents.FundsDeposited(
                tx.getId(), command.customerId(), command.amountEur(), tx.getCreatedAt()));
        return new LedgerResult(tx.getId(), tx.getType(), true);
    }

    /**
     * BUY: customer pays EUR to the house and receives gold from it. SELL is the mirror image.
     * Four postings, two per asset, each pair summing to zero.
     */
    @Transactional
    public LedgerResult trade(TradeCommand command) {
        accounts.ensureCustomerAccounts(command.customerId());
        UUID customerEur = accountId(command.customerId(), EUR);
        UUID customerXau = accountId(command.customerId(), XAU);
        UUID houseEur = accountId(AccountRepository.HOUSE, EUR);
        UUID houseXau = accountId(AccountRepository.HOUSE, XAU);

        BigDecimal eur = command.total();
        BigDecimal grams = command.grams();
        if (command.side() == TradeSide.SELL) {
            eur = eur.negate();
            grams = grams.negate();
        }
        TransactionType type = command.side() == TradeSide.BUY ? TransactionType.BUY : TransactionType.SELL;

        LedgerTransaction tx = new LedgerTransaction(command.idempotencyKey(), command.fingerprint(), type,
                clock.instant())
                .post(customerEur, EUR, eur.negate())
                .post(houseEur, EUR, eur)
                .post(houseXau, XAU, grams.negate())
                .post(customerXau, XAU, grams);

        commit(tx, command.customerId());
        outbox.append(command.customerId(), "GoldTraded", new LedgerEvents.GoldTraded(
                tx.getId(), command.customerId(), command.side(), command.grams(), command.pricePerGram(),
                command.total(), tx.getCreatedAt()));
        return new LedgerResult(tx.getId(), tx.getType(), true);
    }

    private void commit(LedgerTransaction tx, String customerId) {
        tx.assertBalanced();
        transactions.insertNow(tx);
        // Lock rows in a globally consistent order (by account id) so two transactions touching the same
        // accounts can never wait on each other in a cycle.
        tx.getPostings().stream()
                .sorted(Comparator.comparing(Posting::getAccountId))
                .forEach(posting -> {
                    if (!accounts.applyDelta(posting.getAccountId(), posting.getAmount())) {
                        // Throwing rolls back the whole transaction, including the postings already inserted.
                        throw new InsufficientBalanceException(customerId);
                    }
                });
    }

    private UUID accountId(String ownerId, Asset asset) {
        return accounts.findId(ownerId, asset)
                .orElseThrow(() -> new IllegalStateException("No " + asset + " account for " + ownerId));
    }
}
