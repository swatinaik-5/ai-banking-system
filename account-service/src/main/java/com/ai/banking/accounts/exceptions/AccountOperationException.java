package com.ai.banking.accounts.exceptions;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.CONFLICT)
public class AccountOperationException extends RuntimeException {

    public AccountOperationException(String message) {
        super(message);
    }
}
