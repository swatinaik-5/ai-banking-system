package com.ai.banking.transactions.exceptions;

/**
 * Raised when account-service rejects a command or cannot be reached.
 * {@code outcomeUnknown} is true for transport failures (timeout, connection
 * reset) where the command may still have been applied remotely.
 */
public class AccountServiceException extends RuntimeException {

    private final boolean outcomeUnknown;

    public AccountServiceException(String message, boolean outcomeUnknown, Throwable cause) {
        super(message, cause);
        this.outcomeUnknown = outcomeUnknown;
    }

    public boolean isOutcomeUnknown() {
        return outcomeUnknown;
    }
}
