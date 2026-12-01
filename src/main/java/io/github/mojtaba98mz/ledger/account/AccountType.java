package io.github.mojtaba98mz.ledger.account;

public enum AccountType {
    /** Must never go below zero. */
    CUSTOMER,
    /** The platform's side of every trade; allowed to go negative. */
    HOUSE
}
