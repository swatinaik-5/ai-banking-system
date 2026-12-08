package com.ai.banking.transactions.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public class CreateTransferRequest {

    @NotNull(message = "Source account id is required")
    @Positive(message = "Source account id must be positive")
    private Long fromAccountId;

    @NotNull(message = "Destination account id is required")
    @Positive(message = "Destination account id must be positive")
    private Long toAccountId;

    @NotNull(message = "Transfer amount is required")
    @DecimalMin(value = "0.01", message = "Transfer amount must be greater than zero")
    @Digits(integer = 17, fraction = 2, message = "Transfer amount must have at most 2 decimal places")
    private BigDecimal amount;

    @Pattern(regexp = "[A-Za-z]{3}", message = "Currency must be a 3-letter ISO code")
    private String currency;

    @Size(max = 255, message = "Description must not exceed 255 characters")
    private String description;

    public Long getFromAccountId() {
        return fromAccountId;
    }

    public void setFromAccountId(Long fromAccountId) {
        this.fromAccountId = fromAccountId;
    }

    public Long getToAccountId() {
        return toAccountId;
    }

    public void setToAccountId(Long toAccountId) {
        this.toAccountId = toAccountId;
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
