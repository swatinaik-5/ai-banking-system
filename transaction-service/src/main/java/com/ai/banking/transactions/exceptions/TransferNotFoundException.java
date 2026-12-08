package com.ai.banking.transactions.exceptions;

public class TransferNotFoundException extends RuntimeException {

    public TransferNotFoundException(Long id) {
        super("Transfer not found: " + id);
    }

    public TransferNotFoundException(String sagaId) {
        super("Transfer not found for saga: " + sagaId);
    }
}
