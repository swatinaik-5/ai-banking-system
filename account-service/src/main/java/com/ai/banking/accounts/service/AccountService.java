package com.ai.banking.accounts.service;

import com.ai.banking.accounts.dto.account.AccountResponse;
import com.ai.banking.accounts.dto.account.BalanceResponse;
import com.ai.banking.accounts.dto.account.BlockAccountRequest;
import com.ai.banking.accounts.dto.account.CreateAccountRequest;
import com.ai.banking.accounts.dto.account.CreateHoldRequest;
import com.ai.banking.accounts.dto.account.CreditAccountRequest;
import com.ai.banking.accounts.dto.account.CreditResponse;
import com.ai.banking.accounts.dto.account.HoldResponse;
import com.ai.banking.accounts.dto.account.UpdateAccountLimitRequest;
import java.util.List;

public interface AccountService {

    AccountResponse createAccount(CreateAccountRequest request);

    AccountResponse getAccountById(Long id);

    AccountResponse getAccountByAccountNumber(String accountNumber);

    List<AccountResponse> getAllAccounts();

    BalanceResponse getBalance(Long id);

    AccountResponse blockAccount(Long id, BlockAccountRequest request);

    AccountResponse unblockAccount(Long id);

    AccountResponse updateDailyTransactionLimit(Long id, UpdateAccountLimitRequest request);

    AccountResponse closeAccount(Long id);

    HoldResponse createHold(Long accountId, CreateHoldRequest request);

    HoldResponse captureHold(Long accountId, Long holdId);

    HoldResponse releaseHold(Long accountId, Long holdId);

    List<HoldResponse> getHolds(Long accountId);

    CreditResponse creditAccount(Long accountId, CreditAccountRequest request);
}
