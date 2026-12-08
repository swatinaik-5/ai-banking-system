package com.ai.banking.transactions.exceptions;

/**
 * A request that cannot be accepted as-is: invalid account pair, idempotency key
 * already used with different parameters, or an impossible state transition.
 */
public class TransferOperationException extends RuntimeException {

    public TransferOperationException(String message) {
        super(message);
    }
}
