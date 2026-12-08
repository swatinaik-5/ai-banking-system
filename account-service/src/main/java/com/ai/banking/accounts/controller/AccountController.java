package com.ai.banking.accounts.controller;

import com.ai.banking.accounts.dto.account.AccountResponse;
import com.ai.banking.accounts.dto.account.BalanceResponse;
import com.ai.banking.accounts.dto.account.BlockAccountRequest;
import com.ai.banking.accounts.dto.account.CreateAccountRequest;
import com.ai.banking.accounts.dto.account.CreateHoldRequest;
import com.ai.banking.accounts.dto.account.CreditAccountRequest;
import com.ai.banking.accounts.dto.account.CreditResponse;
import com.ai.banking.accounts.dto.account.HoldResponse;
import com.ai.banking.accounts.dto.account.UpdateAccountLimitRequest;
import com.ai.banking.accounts.service.AccountService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount(@Valid @RequestBody CreateAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(accountService.createAccount(request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> getAccountById(@PathVariable Long id) {
        return ResponseEntity.ok(accountService.getAccountById(id));
    }

    @GetMapping("/number/{accountNumber}")
    public ResponseEntity<AccountResponse> getAccountByAccountNumber(@PathVariable String accountNumber) {
        return ResponseEntity.ok(accountService.getAccountByAccountNumber(accountNumber));
    }

    @GetMapping
    public ResponseEntity<List<AccountResponse>> getAllAccounts() {
        return ResponseEntity.ok(accountService.getAllAccounts());
    }

    @GetMapping("/{id}/balance")
    public ResponseEntity<BalanceResponse> getBalance(@PathVariable Long id) {
        return ResponseEntity.ok(accountService.getBalance(id));
    }

    @PatchMapping("/{id}/block")
    public ResponseEntity<AccountResponse> blockAccount(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) BlockAccountRequest request) {
        return ResponseEntity.ok(accountService.blockAccount(id, request));
    }

    @PatchMapping("/{id}/unblock")
    public ResponseEntity<AccountResponse> unblockAccount(@PathVariable Long id) {
        return ResponseEntity.ok(accountService.unblockAccount(id));
    }

    @PatchMapping("/{id}/limit")
    public ResponseEntity<AccountResponse> updateDailyTransactionLimit(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAccountLimitRequest request) {
        return ResponseEntity.ok(accountService.updateDailyTransactionLimit(id, request));
    }

    @PatchMapping("/{id}/close")
    public ResponseEntity<AccountResponse> closeAccount(@PathVariable Long id) {
        return ResponseEntity.ok(accountService.closeAccount(id));
    }

    @GetMapping("/{id}/holds")
    public ResponseEntity<List<HoldResponse>> getHolds(@PathVariable Long id) {
        return ResponseEntity.ok(accountService.getHolds(id));
    }

    @PostMapping("/{id}/holds")
    public ResponseEntity<HoldResponse> createHold(
            @PathVariable Long id,
            @Valid @RequestBody CreateHoldRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(accountService.createHold(id, request));
    }

    @PostMapping("/{id}/holds/{holdId}/capture")
    public ResponseEntity<HoldResponse> captureHold(@PathVariable Long id, @PathVariable Long holdId) {
        return ResponseEntity.ok(accountService.captureHold(id, holdId));
    }

    @PostMapping("/{id}/holds/{holdId}/release")
    public ResponseEntity<HoldResponse> releaseHold(@PathVariable Long id, @PathVariable Long holdId) {
        return ResponseEntity.ok(accountService.releaseHold(id, holdId));
    }

    @PostMapping("/{id}/credits")
    public ResponseEntity<CreditResponse> creditAccount(
            @PathVariable Long id,
            @Valid @RequestBody CreditAccountRequest request) {
        return ResponseEntity.ok(accountService.creditAccount(id, request));
    }
}
