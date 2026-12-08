package com.ai.banking.accounts.dto.account;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public class CreditAccountRequest {

    @NotBlank(message = "operationId is required for idempotency")
    @Size(max = 64, message = "operationId must not exceed 64 characters")
    private String operationId;

    @NotBlank(message = "sagaId is required")
    @Size(max = 64, message = "sagaId must not exceed 64 characters")
    private String sagaId;

    @NotNull(message = "Credit amount is required")
    @DecimalMin(value = "0.01", message = "Credit amount must be greater than zero")
    @Digits(integer = 17, fraction = 2, message = "Credit amount must have at most 2 decimal places")
    private BigDecimal amount;

    @Pattern(regexp = "[A-Za-z]{3}", message = "Currency must be a 3-letter ISO code")
    private String currency;

    @Size(max = 255, message = "Reason must not exceed 255 characters")
    private String reason;

    public String getOperationId() {
        return operationId;
    }

    public void setOperationId(String operationId) {
        this.operationId = operationId;
    }

    public String getSagaId() {
        return sagaId;
    }

    public void setSagaId(String sagaId) {
        this.sagaId = sagaId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
