package com.ai.banking.accounts.dto.account;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

public class UpdateAccountLimitRequest {

    @NotNull(message = "Daily transaction limit is required")
    @DecimalMin(value = "0.01", message = "Daily transaction limit must be greater than zero")
    @Digits(integer = 17, fraction = 2, message = "Daily transaction limit must have at most 2 decimal places")
    private BigDecimal dailyTransactionLimit;

    public BigDecimal getDailyTransactionLimit() {
        return dailyTransactionLimit;
    }

    public void setDailyTransactionLimit(BigDecimal dailyTransactionLimit) {
        this.dailyTransactionLimit = dailyTransactionLimit;
    }
}
