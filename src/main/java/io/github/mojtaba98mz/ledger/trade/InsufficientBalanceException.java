package io.github.mojtaba98mz.ledger.trade;

public class InsufficientBalanceException extends RuntimeException {

    public InsufficientBalanceException(String customerId) {
        super("Insufficient balance for customer " + customerId);
    }
}
