package com.ai.banking.transactions.enums;

public enum TransferStatus {
    PENDING,
    FUNDS_RESERVED,
    SOURCE_DEBITED,
    COMPLETED,
    COMPENSATING,
    FAILED,
    REQUIRES_REVIEW
}
