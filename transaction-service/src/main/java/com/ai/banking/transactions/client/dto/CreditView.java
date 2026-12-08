package com.ai.banking.transactions.client.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record CreditView(
        String operationId,
        String sagaId,
        Long accountId,
        BigDecimal amount,
        String currency,
        BigDecimal balance,
        Instant creditedAt) {
}
