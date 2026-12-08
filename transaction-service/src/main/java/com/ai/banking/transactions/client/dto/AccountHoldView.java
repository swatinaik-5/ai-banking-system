package com.ai.banking.transactions.client.dto;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Subset of account-service's hold representation used by the orchestrator.
 * Status is a string so this service does not share the account-service enum.
 */
public record AccountHoldView(
        Long holdId,
        String operationId,
        String sagaId,
        Long accountId,
        BigDecimal amount,
        String currency,
        String status,
        Instant capturedAt,
        Instant releasedAt) {
}
