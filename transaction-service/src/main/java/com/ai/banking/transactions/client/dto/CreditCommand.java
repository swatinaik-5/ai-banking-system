package com.ai.banking.transactions.client.dto;

import java.math.BigDecimal;

public record CreditCommand(
        String operationId,
        String sagaId,
        BigDecimal amount,
        String currency,
        String reason) {
}
