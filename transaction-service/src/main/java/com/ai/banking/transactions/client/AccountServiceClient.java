package com.ai.banking.transactions.client;

import com.ai.banking.transactions.client.dto.AccountHoldView;
import com.ai.banking.transactions.client.dto.CreditCommand;
import com.ai.banking.transactions.client.dto.CreditView;
import com.ai.banking.transactions.client.dto.HoldCommand;

public interface AccountServiceClient {

    AccountHoldView createHold(Long accountId, HoldCommand command);

    AccountHoldView captureHold(Long accountId, Long holdId);

    AccountHoldView releaseHold(Long accountId, Long holdId);

    CreditView credit(Long accountId, CreditCommand command);
}
