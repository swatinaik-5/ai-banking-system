package com.ai.banking.accounts.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class AccountHoldNotFoundException extends RuntimeException {

    public AccountHoldNotFoundException(Long id) {
        super("Account hold not found with id: " + id);
    }
}
