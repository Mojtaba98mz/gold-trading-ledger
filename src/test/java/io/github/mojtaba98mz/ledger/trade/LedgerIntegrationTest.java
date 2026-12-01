package io.github.mojtaba98mz.ledger.trade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import io.github.mojtaba98mz.ledger.support.Concurrently;
import io.github.mojtaba98mz.ledger.support.IntegrationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class LedgerIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private TradingFacade trading;

    private final String customer = "cust-" + UUID.randomUUID();

    @AfterEach
    void ledgerStaysConsistent() {
        assertThat(unbalancedAssets()).as("assets whose postings do not sum to zero").isZero();
        assertThat(accountsOutOfSyncWithPostings()).as("balances that differ from their postings").isZero();
    }

    @Test
    void buyingGoldMovesMoneyToTheHouseAndGoldToTheCustomer() {
        deposit("1000.00");

        trading.trade(trade("buy-1", TradeSide.BUY, "2.5", "80.00"));

        assertThat(balances(customer).get("EUR")).isEqualByComparingTo("800.00");
        assertThat(balances(customer).get("XAU")).isEqualByComparingTo("2.5");
    }

    @Test
    void sellingGoldReturnsMoneyAtTheNewPrice() {
        deposit("1000.00");
        trading.trade(trade("buy-1", TradeSide.BUY, "2", "80.00"));

        trading.trade(trade("sell-1", TradeSide.SELL, "1", "90.00"));

        assertThat(balances(customer).get("EUR")).isEqualByComparingTo("930.00");
        assertThat(balances(customer).get("XAU")).isEqualByComparingTo("1");
    }

    @Test
    void buyWithoutEnoughMoneyIsRejectedAndLeavesNoTrace() {
        deposit("100.00");

        assertThatThrownBy(() -> trading.trade(trade("buy-1", TradeSide.BUY, "2", "80.00")))
                .isInstanceOf(InsufficientBalanceException.class);

        assertThat(balances(customer).get("EUR")).isEqualByComparingTo("100.00");
        assertThat(count("SELECT count(*) FROM ledger_transactions")).isEqualTo(1); // the deposit only
        assertThat(count("SELECT count(*) FROM outbox_events WHERE event_type = 'GoldTraded'")).isZero();
    }

    @Test
    void customerCannotSellGoldTheyDoNotOwn() {
        deposit("100.00");

        assertThatThrownBy(() -> trading.trade(trade("sell-1", TradeSide.SELL, "1", "80.00")))
                .isInstanceOf(InsufficientBalanceException.class);
        assertThat(balances(customer).get("XAU")).isEqualByComparingTo("0");
    }

    @Test
    void concurrentBuysNeverOverdrawTheCustomer() throws Exception {
        deposit("1000.00");
        AtomicInteger rejected = new AtomicInteger();

        // 20 different buys of 100 EUR each against a 1000 EUR balance, all at once.
        List<Boolean> filled = Concurrently.run(20, () -> {
            try {
                trading.trade(trade("buy-" + UUID.randomUUID(), TradeSide.BUY, "1", "100.00"));
                return true;
            } catch (InsufficientBalanceException e) {
                rejected.incrementAndGet();
                return false;
            }
        });

        assertThat(filled).filteredOn(f -> f).hasSize(10);
        assertThat(rejected).hasValue(10);
        assertThat(balances(customer).get("EUR")).isEqualByComparingTo("0");
        assertThat(balances(customer).get("XAU")).isEqualByComparingTo("10");
    }

    @Test
    void concurrentRetriesOfOneTradeMoveMoneyOnce() throws Exception {
        deposit("1000.00");
        TradeCommand sameTrade = trade("buy-retried", TradeSide.BUY, "1", "100.00");

        List<LedgerResult> results = Concurrently.run(10, () -> trading.trade(sameTrade));

        assertThat(results).extracting(LedgerResult::transactionId).containsOnly(results.get(0).transactionId());
        assertThat(results).filteredOn(LedgerResult::created).hasSize(1);
        assertThat(balances(customer).get("EUR")).isEqualByComparingTo("900.00");
    }

    @Test
    void reusingAKeyForADifferentTradeIsRejected() {
        deposit("1000.00");
        trading.trade(trade("buy-1", TradeSide.BUY, "1", "100.00"));

        assertThatThrownBy(() -> trading.trade(trade("buy-1", TradeSide.BUY, "5", "100.00")))
                .isInstanceOf(IdempotencyKeyReuseException.class);
        assertThat(balances(customer).get("XAU")).isEqualByComparingTo("1");
    }

    private void deposit(String amount) {
        trading.deposit(new DepositCommand("deposit-" + customer, customer, new BigDecimal(amount)));
    }

    private TradeCommand trade(String key, TradeSide side, String grams, String price) {
        return new TradeCommand(customer + ":" + key, customer, side, new BigDecimal(grams), new BigDecimal(price));
    }
}
