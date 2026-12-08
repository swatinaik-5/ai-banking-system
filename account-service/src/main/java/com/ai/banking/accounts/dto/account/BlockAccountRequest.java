package com.ai.banking.accounts.dto.account;

import jakarta.validation.constraints.Size;

public class BlockAccountRequest {

    @Size(max = 255, message = "Block reason must not exceed 255 characters")
    private String reason;

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
