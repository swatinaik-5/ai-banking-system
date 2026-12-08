package com.ai.banking.accounts.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ai.banking.accounts.dto.account.AccountResponse;
import com.ai.banking.accounts.dto.account.BalanceResponse;
import com.ai.banking.accounts.dto.account.BlockAccountRequest;
import com.ai.banking.accounts.dto.account.CreateAccountRequest;
import com.ai.banking.accounts.dto.account.CreateHoldRequest;
import com.ai.banking.accounts.dto.account.CreditAccountRequest;
import com.ai.banking.accounts.dto.account.CreditResponse;
import com.ai.banking.accounts.dto.account.HoldResponse;
import com.ai.banking.accounts.dto.account.UpdateAccountLimitRequest;
import com.ai.banking.accounts.entity.Account;
import com.ai.banking.accounts.entity.AccountHold;
import com.ai.banking.accounts.entity.AccountLedgerEntry;
import com.ai.banking.accounts.entity.Customer;
import com.ai.banking.accounts.enums.AccountStatus;
import com.ai.banking.accounts.enums.AccountType;
import com.ai.banking.accounts.enums.HoldStatus;
import com.ai.banking.accounts.enums.LedgerEntryType;
import com.ai.banking.accounts.exceptions.AccountNotFoundException;
import com.ai.banking.accounts.exceptions.AccountOperationException;
import com.ai.banking.accounts.repository.AccountHoldRepository;
import com.ai.banking.accounts.repository.AccountLedgerEntryRepository;
import com.ai.banking.accounts.repository.AccountRepository;
import com.ai.banking.accounts.repository.CustomerRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class AccountServiceImplTest {

    private AccountRepository accountRepository;
    private CustomerRepository customerRepository;
    private AccountHoldRepository holdRepository;
    private AccountLedgerEntryRepository ledgerRepository;
    private AccountServiceImpl accountService;

    @BeforeEach
    void setUp() {
        accountRepository = mock(AccountRepository.class);
        customerRepository = mock(CustomerRepository.class);
        holdRepository = mock(AccountHoldRepository.class);
        ledgerRepository = mock(AccountLedgerEntryRepository.class);
        accountService = new AccountServiceImpl(
                accountRepository, customerRepository, holdRepository, ledgerRepository);
        when(accountRepository.findByIdForUpdate(any()))
                .thenAnswer(invocation -> accountRepository.findById(invocation.getArgument(0)));
    }

    @Test
    void createAccountSavesCustomerAndAccount() {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setFullName("Jane Doe");
        request.setEmail("jane@example.com");
        request.setPhone("9876543210");
        request.setAccountType(AccountType.CURRENT);
        request.setCurrency("usd");
        request.setInitialBalance(new BigDecimal("500.00"));
        request.setDailyTransactionLimit(new BigDecimal("1000.00"));

        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
            Customer customer = invocation.getArgument(0);
            customer.setId(10L);
            return customer;
        });
        stubAccountSave();

        AccountResponse response = accountService.createAccount(request);

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getAccountNumber()).startsWith("ACC");
        assertThat(response.getAccountType()).isEqualTo(AccountType.CURRENT);
        assertThat(response.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(response.getCurrency()).isEqualTo("USD");
        assertThat(response.getBalance()).isEqualByComparingTo("500.00");
        assertThat(response.getDailyTransactionLimit()).isEqualByComparingTo("1000.00");
        assertThat(response.getCustomer().getId()).isEqualTo(10L);
        assertThat(response.getCustomer().getFullName()).isEqualTo("Jane Doe");
        assertThat(response.getCustomer().getEmail()).isEqualTo("jane@example.com");
        assertThat(response.getCustomer().getPhone()).isEqualTo("9876543210");

        verify(customerRepository).save(any(Customer.class));
        verify(accountRepository).save(any(Account.class));
    }

    @Test
    void createAccountAppliesDefaults() {
        CreateAccountRequest request = new CreateAccountRequest();
        request.setFullName("Jane Doe");
        request.setEmail("jane@example.com");

        when(customerRepository.save(any(Customer.class))).thenAnswer(invocation -> {
            Customer customer = invocation.getArgument(0);
            customer.setId(10L);
            return customer;
        });
        stubAccountSave();

        AccountResponse response = accountService.createAccount(request);

        assertThat(response.getAccountType()).isEqualTo(AccountType.SAVINGS);
        assertThat(response.getCurrency()).isEqualTo("INR");
        assertThat(response.getBalance()).isEqualByComparingTo("0");
        assertThat(response.getDailyTransactionLimit()).isEqualByComparingTo("100000.00");
    }

    @Test
    void getAccountByIdReturnsAccount() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        AccountResponse response = accountService.getAccountById(1L);

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getAccountNumber()).isEqualTo("ACC123");
        assertThat(response.getCustomer().getFullName()).isEqualTo("Jane Doe");
    }

    @Test
    void getAccountByIdThrowsWhenMissing() {
        when(accountRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getAccountById(99L))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessageContaining("99");
    }

    @Test
    void getAccountByAccountNumberReturnsAccount() {
        when(accountRepository.findByAccountNumber("ACC123")).thenReturn(Optional.of(sampleAccount()));

        AccountResponse response = accountService.getAccountByAccountNumber("ACC123");

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getAccountNumber()).isEqualTo("ACC123");
    }

    @Test
    void getAccountByAccountNumberThrowsWhenMissing() {
        when(accountRepository.findByAccountNumber("MISSING")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getAccountByAccountNumber("MISSING"))
                .isInstanceOf(AccountNotFoundException.class)
                .hasMessageContaining("MISSING");
    }

    @Test
    void getAllAccountsReturnsMappedAccounts() {
        when(accountRepository.findAll()).thenReturn(List.of(sampleAccount()));

        List<AccountResponse> responses = accountService.getAllAccounts();

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).getAccountNumber()).isEqualTo("ACC123");
    }

    @Test
    void getBalanceReturnsBalanceDetails() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHoldAmount(1L)).thenReturn(new BigDecimal("100.00"));

        BalanceResponse response = accountService.getBalance(1L);

        assertThat(response.getAccountId()).isEqualTo(1L);
        assertThat(response.getAccountNumber()).isEqualTo("ACC123");
        assertThat(response.getCurrency()).isEqualTo("INR");
        assertThat(response.getBalance()).isEqualByComparingTo("500.00");
        assertThat(response.getHeldAmount()).isEqualByComparingTo("100.00");
        assertThat(response.getAvailableBalance()).isEqualByComparingTo("400.00");
        assertThat(response.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(response.getAsOf()).isEqualTo(account.getUpdatedAt());
    }

    @Test
    void getBalanceThrowsWhenAccountMissing() {
        when(accountRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accountService.getBalance(99L))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void blockAccountBlocksActiveAccount() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();

        BlockAccountRequest request = new BlockAccountRequest();
        request.setReason("Suspicious transaction activity");

        AccountResponse response = accountService.blockAccount(1L, request);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(response.getBlockReason()).isEqualTo("Suspicious transaction activity");
        assertThat(response.getBlockedAt()).isNotNull();
        verify(accountRepository).save(account);
    }

    @Test
    void blockAccountAppliesDefaultReasonWhenMissing() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();

        AccountResponse response = accountService.blockAccount(1L, null);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(response.getBlockReason()).isEqualTo("Fraud activity");
    }

    @Test
    void blockAccountIsIdempotentForBlockedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.BLOCKED);
        account.setBlockReason("Already reported");
        account.setBlockedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();

        AccountResponse response = accountService.blockAccount(1L, null);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.BLOCKED);
        assertThat(response.getBlockReason()).isEqualTo("Already reported");
        assertThat(response.getBlockedAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void blockAccountThrowsForClosedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.CLOSED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.blockAccount(1L, null))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Closed account cannot be blocked");
    }

    @Test
    void unblockAccountRestoresActiveStatus() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.BLOCKED);
        account.setBlockReason("Fraud");
        account.setBlockedAt(Instant.now());
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();

        AccountResponse response = accountService.unblockAccount(1L);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(response.getBlockReason()).isNull();
        assertThat(response.getBlockedAt()).isNull();
        verify(accountRepository).save(account);
    }

    @Test
    void unblockAccountReturnsActiveAccountUnchanged() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        AccountResponse response = accountService.unblockAccount(1L);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.ACTIVE);
    }

    @Test
    void unblockAccountThrowsForClosedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.CLOSED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.unblockAccount(1L))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Closed account cannot be unblocked");
    }

    @Test
    void updateDailyTransactionLimitUpdatesActiveAccount() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();

        UpdateAccountLimitRequest request = new UpdateAccountLimitRequest();
        request.setDailyTransactionLimit(new BigDecimal("25000.00"));

        AccountResponse response = accountService.updateDailyTransactionLimit(1L, request);

        assertThat(response.getDailyTransactionLimit()).isEqualByComparingTo("25000.00");
        verify(accountRepository).save(account);
    }

    @Test
    void updateDailyTransactionLimitThrowsForBlockedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.BLOCKED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        UpdateAccountLimitRequest request = new UpdateAccountLimitRequest();
        request.setDailyTransactionLimit(new BigDecimal("25000.00"));

        assertThatThrownBy(() -> accountService.updateDailyTransactionLimit(1L, request))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("active accounts");
    }

    @Test
    void closeAccountClosesZeroBalanceAccount() {
        Account account = sampleAccount();
        account.setBalance(BigDecimal.ZERO);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();

        AccountResponse response = accountService.closeAccount(1L);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.CLOSED);
        assertThat(response.getClosedAt()).isNotNull();
        verify(accountRepository).save(account);
    }

    @Test
    void closeAccountIsIdempotentForClosedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.CLOSED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        AccountResponse response = accountService.closeAccount(1L);

        assertThat(response.getStatus()).isEqualTo(AccountStatus.CLOSED);
    }

    @Test
    void closeAccountThrowsWhenBalanceIsNotZero() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.closeAccount(1L))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("balance must be zero");
    }

    @Test
    void closeAccountThrowsWhenBlocked() {
        Account account = sampleAccount();
        account.setBalance(BigDecimal.ZERO);
        account.setStatus(AccountStatus.BLOCKED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.closeAccount(1L))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Unblock the account");
    }

    @Test
    void closeAccountThrowsWhenActiveHoldsExist() {
        Account account = sampleAccount();
        account.setBalance(BigDecimal.ZERO);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHoldAmount(1L)).thenReturn(new BigDecimal("50.00"));

        assertThatThrownBy(() -> accountService.closeAccount(1L))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("active holds");
    }

    @Test
    void createHoldReservesAvailableFunds() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHoldAmount(1L)).thenReturn(new BigDecimal("100.00"));
        stubHoldSave();

        HoldResponse response = accountService.createHold(1L, holdRequest("op-1", "saga-1", "400.00"));

        assertThat(response.getHoldId()).isEqualTo(1L);
        assertThat(response.getOperationId()).isEqualTo("op-1");
        assertThat(response.getSagaId()).isEqualTo("saga-1");
        assertThat(response.getAccountId()).isEqualTo(1L);
        assertThat(response.getAccountNumber()).isEqualTo("ACC123");
        assertThat(response.getAmount()).isEqualByComparingTo("400.00");
        assertThat(response.getCurrency()).isEqualTo("INR");
        assertThat(response.getStatus()).isEqualTo(HoldStatus.ACTIVE);
        verify(holdRepository).save(any(AccountHold.class));
    }

    @Test
    void createHoldIsIdempotentForSameOperation() {
        Account account = sampleAccount();
        AccountHold existing = sampleHold(account);
        when(holdRepository.findByOperationId("op-1")).thenReturn(Optional.of(existing));

        HoldResponse response = accountService.createHold(1L, holdRequest("op-1", "saga-1", "100.00"));

        assertThat(response.getHoldId()).isEqualTo(5L);
        assertThat(response.getStatus()).isEqualTo(HoldStatus.ACTIVE);
    }

    @Test
    void createHoldRejectsReusedOperationWithDifferentParameters() {
        Account account = sampleAccount();
        AccountHold existing = sampleHold(account);
        when(holdRepository.findByOperationId("op-1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> accountService.createHold(1L, holdRequest("op-1", "saga-1", "200.00")))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("different hold parameters");
    }

    @Test
    void createHoldRejectsInsufficientAvailableBalance() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.sumActiveHoldAmount(1L)).thenReturn(new BigDecimal("400.00"));

        assertThatThrownBy(() -> accountService.createHold(1L, holdRequest("op-2", "saga-1", "200.00")))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Insufficient available balance");
    }

    @Test
    void createHoldRejectsBlockedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.BLOCKED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.createHold(1L, holdRequest("op-2", "saga-1", "100.00")))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("active accounts");
    }

    @Test
    void createHoldRejectsAmountAboveDailyLimit() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.createHold(1L, holdRequest("op-2", "saga-1", "1500.00")))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("daily transaction limit");
    }

    @Test
    void createHoldRejectsCurrencyMismatch() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        CreateHoldRequest request = holdRequest("op-2", "saga-1", "100.00");
        request.setCurrency("USD");

        assertThatThrownBy(() -> accountService.createHold(1L, request))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Currency does not match");
    }

    @Test
    void captureHoldDebitsAccountAndRecordsLedgerEntry() {
        Account account = sampleAccount();
        AccountHold hold = sampleHold(account);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.findByIdAndAccountId(5L, 1L)).thenReturn(Optional.of(hold));
        stubAccountSave();
        stubHoldSave();

        HoldResponse response = accountService.captureHold(1L, 5L);

        assertThat(response.getStatus()).isEqualTo(HoldStatus.CAPTURED);
        assertThat(response.getCapturedAt()).isNotNull();
        assertThat(account.getBalance()).isEqualByComparingTo("400.00");

        ArgumentCaptor<AccountLedgerEntry> captor = ArgumentCaptor.forClass(AccountLedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        AccountLedgerEntry entry = captor.getValue();
        assertThat(entry.getOperationId()).isEqualTo("capture:op-1");
        assertThat(entry.getSagaId()).isEqualTo("saga-1");
        assertThat(entry.getEntryType()).isEqualTo(LedgerEntryType.DEBIT);
        assertThat(entry.getAmount()).isEqualByComparingTo("100.00");
        assertThat(entry.getBalanceAfter()).isEqualByComparingTo("400.00");
    }

    @Test
    void captureHoldIsIdempotentForCapturedHold() {
        Account account = sampleAccount();
        AccountHold hold = sampleHold(account);
        hold.setStatus(HoldStatus.CAPTURED);
        hold.setCapturedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.findByIdAndAccountId(5L, 1L)).thenReturn(Optional.of(hold));

        HoldResponse response = accountService.captureHold(1L, 5L);

        assertThat(response.getStatus()).isEqualTo(HoldStatus.CAPTURED);
        assertThat(account.getBalance()).isEqualByComparingTo("500.00");
    }

    @Test
    void captureHoldThrowsForReleasedHold() {
        Account account = sampleAccount();
        AccountHold hold = sampleHold(account);
        hold.setStatus(HoldStatus.RELEASED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.findByIdAndAccountId(5L, 1L)).thenReturn(Optional.of(hold));

        assertThatThrownBy(() -> accountService.captureHold(1L, 5L))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Released hold cannot be captured");
    }

    @Test
    void releaseHoldReleasesReservedFunds() {
        Account account = sampleAccount();
        AccountHold hold = sampleHold(account);
        when(holdRepository.findByIdAndAccountId(5L, 1L)).thenReturn(Optional.of(hold));
        stubHoldSave();

        HoldResponse response = accountService.releaseHold(1L, 5L);

        assertThat(response.getStatus()).isEqualTo(HoldStatus.RELEASED);
        assertThat(response.getReleasedAt()).isNotNull();
        assertThat(account.getBalance()).isEqualByComparingTo("500.00");
        verify(holdRepository).save(hold);
    }

    @Test
    void releaseHoldIsIdempotentForReleasedHold() {
        Account account = sampleAccount();
        AccountHold hold = sampleHold(account);
        hold.setStatus(HoldStatus.RELEASED);
        hold.setReleasedAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(holdRepository.findByIdAndAccountId(5L, 1L)).thenReturn(Optional.of(hold));

        HoldResponse response = accountService.releaseHold(1L, 5L);

        assertThat(response.getStatus()).isEqualTo(HoldStatus.RELEASED);
        assertThat(response.getReleasedAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void releaseHoldThrowsForCapturedHold() {
        Account account = sampleAccount();
        AccountHold hold = sampleHold(account);
        hold.setStatus(HoldStatus.CAPTURED);
        when(holdRepository.findByIdAndAccountId(5L, 1L)).thenReturn(Optional.of(hold));

        assertThatThrownBy(() -> accountService.releaseHold(1L, 5L))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("Captured hold cannot be released");
    }

    @Test
    void getHoldsReturnsAccountHolds() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        when(holdRepository.findByAccount_IdOrderByCreatedAtDesc(1L))
                .thenReturn(List.of(sampleHold(account)));

        List<HoldResponse> holds = accountService.getHolds(1L);

        assertThat(holds).hasSize(1);
        assertThat(holds.get(0).getOperationId()).isEqualTo("op-1");
    }

    @Test
    void creditAccountIncreasesBalanceAndRecordsLedgerEntry() {
        Account account = sampleAccount();
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));
        stubAccountSave();
        stubLedgerSave();

        CreditResponse response = accountService.creditAccount(
                1L, creditRequest("credit-1", "saga-1", "250.00"));

        assertThat(response.getAccountId()).isEqualTo(1L);
        assertThat(response.getAmount()).isEqualByComparingTo("250.00");
        assertThat(response.getBalance()).isEqualByComparingTo("750.00");
        assertThat(response.getCreditedAt()).isNotNull();
        assertThat(account.getBalance()).isEqualByComparingTo("750.00");

        ArgumentCaptor<AccountLedgerEntry> captor = ArgumentCaptor.forClass(AccountLedgerEntry.class);
        verify(ledgerRepository).save(captor.capture());
        assertThat(captor.getValue().getEntryType()).isEqualTo(LedgerEntryType.CREDIT);
        assertThat(captor.getValue().getBalanceAfter()).isEqualByComparingTo("750.00");
    }

    @Test
    void creditAccountIsIdempotentForSameOperation() {
        Account account = sampleAccount();
        AccountLedgerEntry existing = sampleCreditEntry(account);
        when(ledgerRepository.findByOperationId("credit-1")).thenReturn(Optional.of(existing));

        CreditResponse response = accountService.creditAccount(
                1L, creditRequest("credit-1", "saga-1", "250.00"));

        assertThat(response.getBalance()).isEqualByComparingTo("750.00");
        assertThat(response.getCreditedAt()).isEqualTo(Instant.parse("2026-01-01T00:00:00Z"));
    }

    @Test
    void creditAccountRejectsBlockedAccount() {
        Account account = sampleAccount();
        account.setStatus(AccountStatus.BLOCKED);
        when(accountRepository.findById(1L)).thenReturn(Optional.of(account));

        assertThatThrownBy(() -> accountService.creditAccount(
                1L, creditRequest("credit-1", "saga-1", "250.00")))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("active accounts");
    }

    @Test
    void creditAccountRejectsReusedOperationWithDifferentParameters() {
        Account account = sampleAccount();
        AccountLedgerEntry existing = sampleCreditEntry(account);
        when(ledgerRepository.findByOperationId("credit-1")).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> accountService.creditAccount(
                1L, creditRequest("credit-1", "saga-1", "300.00")))
                .isInstanceOf(AccountOperationException.class)
                .hasMessageContaining("different credit parameters");
    }

    private void stubAccountSave() {
        when(accountRepository.save(any(Account.class))).thenAnswer(invocation -> {
            Account account = invocation.getArgument(0);
            account.setId(1L);
            return account;
        });
    }

    private void stubHoldSave() {
        when(holdRepository.save(any(AccountHold.class))).thenAnswer(invocation -> {
            AccountHold hold = invocation.getArgument(0);
            if (hold.getId() == null) {
                hold.setId(1L);
            }
            return hold;
        });
    }

    private void stubLedgerSave() {
        when(ledgerRepository.save(any(AccountLedgerEntry.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private CreateHoldRequest holdRequest(String operationId, String sagaId, String amount) {
        CreateHoldRequest request = new CreateHoldRequest();
        request.setOperationId(operationId);
        request.setSagaId(sagaId);
        request.setAmount(new BigDecimal(amount));
        request.setCurrency("INR");
        request.setReason("Transfer reserve");
        return request;
    }

    private CreditAccountRequest creditRequest(String operationId, String sagaId, String amount) {
        CreditAccountRequest request = new CreditAccountRequest();
        request.setOperationId(operationId);
        request.setSagaId(sagaId);
        request.setAmount(new BigDecimal(amount));
        request.setCurrency("INR");
        request.setReason("Transfer credit");
        return request;
    }

    private AccountHold sampleHold(Account account) {
        AccountHold hold = new AccountHold();
        hold.setId(5L);
        hold.setOperationId("op-1");
        hold.setSagaId("saga-1");
        hold.setAccount(account);
        hold.setAmount(new BigDecimal("100.00"));
        hold.setCurrency("INR");
        hold.setStatus(HoldStatus.ACTIVE);
        hold.setReason("Transfer reserve");
        return hold;
    }

    private AccountLedgerEntry sampleCreditEntry(Account account) {
        AccountLedgerEntry entry = new AccountLedgerEntry();
        entry.setId(7L);
        entry.setOperationId("credit-1");
        entry.setSagaId("saga-1");
        entry.setAccount(account);
        entry.setEntryType(LedgerEntryType.CREDIT);
        entry.setAmount(new BigDecimal("250.00"));
        entry.setCurrency("INR");
        entry.setBalanceAfter(new BigDecimal("750.00"));
        ReflectionTestUtils.setField(entry, "createdAt", Instant.parse("2026-01-01T00:00:00Z"));
        return entry;
    }

    private Account sampleAccount() {
        Customer customer = new Customer();
        customer.setId(10L);
        customer.setFullName("Jane Doe");
        customer.setEmail("jane@example.com");
        customer.setPhone("9876543210");

        Account account = new Account();
        account.setId(1L);
        account.setAccountNumber("ACC123");
        account.setCustomer(customer);
        account.setAccountType(AccountType.SAVINGS);
        account.setStatus(AccountStatus.ACTIVE);
        account.setCurrency("INR");
        account.setBalance(new BigDecimal("500.00"));
        account.setDailyTransactionLimit(new BigDecimal("1000.00"));
        return account;
    }
}
