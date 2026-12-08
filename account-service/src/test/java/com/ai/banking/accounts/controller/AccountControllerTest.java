package com.ai.banking.accounts.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ai.banking.accounts.dto.account.AccountResponse;
import com.ai.banking.accounts.dto.account.BalanceResponse;
import com.ai.banking.accounts.dto.account.BlockAccountRequest;
import com.ai.banking.accounts.dto.account.CreateAccountRequest;
import com.ai.banking.accounts.dto.account.CreateHoldRequest;
import com.ai.banking.accounts.dto.account.CreditAccountRequest;
import com.ai.banking.accounts.dto.account.CreditResponse;
import com.ai.banking.accounts.dto.account.HoldResponse;
import com.ai.banking.accounts.dto.account.UpdateAccountLimitRequest;
import com.ai.banking.accounts.dto.customer.CustomerResponse;
import com.ai.banking.accounts.enums.AccountStatus;
import com.ai.banking.accounts.enums.AccountType;
import com.ai.banking.accounts.enums.HoldStatus;
import com.ai.banking.accounts.exceptions.AccountNotFoundException;
import com.ai.banking.accounts.exceptions.AccountOperationException;
import com.ai.banking.accounts.service.AccountService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class AccountControllerTest {

    private AccountService accountService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        accountService = mock(AccountService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AccountController(accountService))
                .build();
    }

    @Test
    void createAccountReturnsCreatedAccount() throws Exception {
        AccountResponse response = sampleResponse();
        when(accountService.createAccount(any(CreateAccountRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "Jane Doe",
                                  "email": "jane@example.com",
                                  "phone": "9876543210",
                                  "accountType": "SAVINGS",
                                  "currency": "INR",
                                  "initialBalance": 500.00,
                                  "dailyTransactionLimit": 1000.00
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.accountNumber").value("ACC123"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.accountType").value("SAVINGS"))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.balance").value(500.00))
                .andExpect(jsonPath("$.customer.fullName").value("Jane Doe"));
    }

    @Test
    void createAccountRejectsInvalidRequest() throws Exception {
        mockMvc.perform(post("/api/accounts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fullName": "",
                                  "email": "not-an-email",
                                  "initialBalance": -10.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getAccountByIdReturnsAccount() throws Exception {
        when(accountService.getAccountById(1L)).thenReturn(sampleResponse());

        mockMvc.perform(get("/api/accounts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountNumber").value("ACC123"));
    }

    @Test
    void getAccountByIdReturnsNotFound() throws Exception {
        when(accountService.getAccountById(99L)).thenThrow(new AccountNotFoundException(99L));

        mockMvc.perform(get("/api/accounts/99"))
                .andExpect(status().isNotFound());
    }

    @Test
    void getAccountByAccountNumberReturnsAccount() throws Exception {
        when(accountService.getAccountByAccountNumber("ACC123")).thenReturn(sampleResponse());

        mockMvc.perform(get("/api/accounts/number/ACC123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.accountNumber").value("ACC123"));
    }

    @Test
    void getAllAccountsReturnsAccounts() throws Exception {
        when(accountService.getAllAccounts()).thenReturn(List.of(sampleResponse()));

        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].accountNumber").value("ACC123"));
    }

    @Test
    void getBalanceReturnsBalance() throws Exception {
        when(accountService.getBalance(1L)).thenReturn(sampleBalance());

        mockMvc.perform(get("/api/accounts/1/balance"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(1))
                .andExpect(jsonPath("$.accountNumber").value("ACC123"))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.balance").value(500.00))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void blockAccountReturnsBlockedAccount() throws Exception {
        when(accountService.blockAccount(eq(1L), any(BlockAccountRequest.class)))
                .thenReturn(blockedResponse());

        mockMvc.perform(patch("/api/accounts/1/block")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Suspicious transaction activity"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BLOCKED"))
                .andExpect(jsonPath("$.blockReason").value("Suspicious transaction activity"))
                .andExpect(jsonPath("$.blockedAt").isNotEmpty());
    }

    @Test
    void blockAccountReturnsConflictForClosedAccount() throws Exception {
        when(accountService.blockAccount(eq(1L), any(BlockAccountRequest.class)))
                .thenThrow(new AccountOperationException("Closed account cannot be blocked"));

        mockMvc.perform(patch("/api/accounts/1/block")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason": "Fraud"}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void unblockAccountReturnsActiveAccount() throws Exception {
        when(accountService.unblockAccount(1L)).thenReturn(sampleResponse());

        mockMvc.perform(patch("/api/accounts/1/unblock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void updateDailyTransactionLimitUpdatesLimit() throws Exception {
        AccountResponse updated = sampleResponse();
        updated.setDailyTransactionLimit(new BigDecimal("25000.00"));
        when(accountService.updateDailyTransactionLimit(eq(1L), any(UpdateAccountLimitRequest.class)))
                .thenReturn(updated);

        mockMvc.perform(patch("/api/accounts/1/limit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dailyTransactionLimit": 25000.00}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dailyTransactionLimit").value(25000.00));
    }

    @Test
    void updateDailyTransactionLimitRejectsMissingValue() throws Exception {
        mockMvc.perform(patch("/api/accounts/1/limit")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void closeAccountReturnsClosedAccount() throws Exception {
        when(accountService.closeAccount(1L)).thenReturn(closedResponse());

        mockMvc.perform(patch("/api/accounts/1/close"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.closedAt").isNotEmpty());
    }

    @Test
    void createHoldReturnsCreatedHold() throws Exception {
        when(accountService.createHold(eq(1L), any(CreateHoldRequest.class)))
                .thenReturn(sampleHold());

        mockMvc.perform(post("/api/accounts/1/holds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "operationId": "op-1",
                                  "sagaId": "saga-1",
                                  "amount": 100.00,
                                  "currency": "INR",
                                  "reason": "Transfer reserve"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.holdId").value(5))
                .andExpect(jsonPath("$.operationId").value("op-1"))
                .andExpect(jsonPath("$.sagaId").value("saga-1"))
                .andExpect(jsonPath("$.accountId").value(1))
                .andExpect(jsonPath("$.amount").value(100.00))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void createHoldRejectsMissingOperationId() throws Exception {
        mockMvc.perform(post("/api/accounts/1/holds")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "sagaId": "saga-1",
                                  "amount": 100.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void captureHoldReturnsCapturedHold() throws Exception {
        HoldResponse captured = sampleHold();
        captured.setStatus(HoldStatus.CAPTURED);
        captured.setCapturedAt(Instant.now());
        when(accountService.captureHold(1L, 5L)).thenReturn(captured);

        mockMvc.perform(post("/api/accounts/1/holds/5/capture"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.holdId").value(5))
                .andExpect(jsonPath("$.status").value("CAPTURED"))
                .andExpect(jsonPath("$.capturedAt").isNotEmpty());
    }

    @Test
    void releaseHoldReturnsReleasedHold() throws Exception {
        HoldResponse released = sampleHold();
        released.setStatus(HoldStatus.RELEASED);
        released.setReleasedAt(Instant.now());
        when(accountService.releaseHold(1L, 5L)).thenReturn(released);

        mockMvc.perform(post("/api/accounts/1/holds/5/release"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"))
                .andExpect(jsonPath("$.releasedAt").isNotEmpty());
    }

    @Test
    void getHoldsReturnsAccountHolds() throws Exception {
        when(accountService.getHolds(1L)).thenReturn(List.of(sampleHold()));

        mockMvc.perform(get("/api/accounts/1/holds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].holdId").value(5))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    @Test
    void creditAccountReturnsUpdatedBalance() throws Exception {
        when(accountService.creditAccount(eq(1L), any(CreditAccountRequest.class)))
                .thenReturn(sampleCredit());

        mockMvc.perform(post("/api/accounts/1/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "operationId": "credit-1",
                                  "sagaId": "saga-1",
                                  "amount": 250.00,
                                  "currency": "INR",
                                  "reason": "Transfer credit"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.operationId").value("credit-1"))
                .andExpect(jsonPath("$.accountId").value(1))
                .andExpect(jsonPath("$.amount").value(250.00))
                .andExpect(jsonPath("$.balance").value(750.00))
                .andExpect(jsonPath("$.creditedAt").isNotEmpty());
    }

    @Test
    void creditAccountRejectsInvalidRequest() throws Exception {
        mockMvc.perform(post("/api/accounts/1/credits")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "operationId": "",
                                  "sagaId": "saga-1",
                                  "amount": 0.00
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    private AccountResponse sampleResponse() {
        CustomerResponse customer = new CustomerResponse();
        customer.setId(10L);
        customer.setFullName("Jane Doe");
        customer.setEmail("jane@example.com");
        customer.setPhone("9876543210");

        AccountResponse response = new AccountResponse();
        response.setId(1L);
        response.setAccountNumber("ACC123");
        response.setAccountType(AccountType.SAVINGS);
        response.setStatus(AccountStatus.ACTIVE);
        response.setCurrency("INR");
        response.setBalance(new BigDecimal("500.00"));
        response.setDailyTransactionLimit(new BigDecimal("1000.00"));
        response.setCustomer(customer);
        return response;
    }

    private AccountResponse blockedResponse() {
        AccountResponse response = sampleResponse();
        response.setStatus(AccountStatus.BLOCKED);
        response.setBlockReason("Suspicious transaction activity");
        response.setBlockedAt(Instant.now());
        return response;
    }

    private AccountResponse closedResponse() {
        AccountResponse response = sampleResponse();
        response.setStatus(AccountStatus.CLOSED);
        response.setBalance(BigDecimal.ZERO);
        response.setClosedAt(Instant.now());
        return response;
    }

    private BalanceResponse sampleBalance() {
        BalanceResponse response = new BalanceResponse();
        response.setAccountId(1L);
        response.setAccountNumber("ACC123");
        response.setCurrency("INR");
        response.setBalance(new BigDecimal("500.00"));
        response.setHeldAmount(new BigDecimal("100.00"));
        response.setAvailableBalance(new BigDecimal("400.00"));
        response.setStatus(AccountStatus.ACTIVE);
        response.setAsOf(Instant.now());
        return response;
    }

    private HoldResponse sampleHold() {
        HoldResponse response = new HoldResponse();
        response.setHoldId(5L);
        response.setOperationId("op-1");
        response.setSagaId("saga-1");
        response.setAccountId(1L);
        response.setAccountNumber("ACC123");
        response.setAmount(new BigDecimal("100.00"));
        response.setCurrency("INR");
        response.setStatus(HoldStatus.ACTIVE);
        response.setReason("Transfer reserve");
        response.setCreatedAt(Instant.now());
        return response;
    }

    private CreditResponse sampleCredit() {
        CreditResponse response = new CreditResponse();
        response.setOperationId("credit-1");
        response.setSagaId("saga-1");
        response.setAccountId(1L);
        response.setAmount(new BigDecimal("250.00"));
        response.setCurrency("INR");
        response.setBalance(new BigDecimal("750.00"));
        response.setCreditedAt(Instant.now());
        return response;
    }
}
