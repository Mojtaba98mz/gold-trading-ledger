package io.github.mojtaba98mz.ledger.trade;

public class IdempotencyKeyReuseException extends RuntimeException {

    public IdempotencyKeyReuseException(String key) {
        super("Idempotency key '" + key + "' was already used with a different request");
    }
}
