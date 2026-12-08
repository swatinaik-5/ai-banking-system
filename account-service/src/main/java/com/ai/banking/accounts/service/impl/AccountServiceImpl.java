package com.ai.banking.accounts.service.impl;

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
import com.ai.banking.accounts.entity.Account;
import com.ai.banking.accounts.entity.AccountHold;
import com.ai.banking.accounts.entity.AccountLedgerEntry;
import com.ai.banking.accounts.entity.Customer;
import com.ai.banking.accounts.enums.AccountStatus;
import com.ai.banking.accounts.enums.AccountType;
import com.ai.banking.accounts.enums.HoldStatus;
import com.ai.banking.accounts.enums.LedgerEntryType;
import com.ai.banking.accounts.exceptions.AccountHoldNotFoundException;
import com.ai.banking.accounts.exceptions.AccountNotFoundException;
import com.ai.banking.accounts.exceptions.AccountOperationException;
import com.ai.banking.accounts.repository.AccountHoldRepository;
import com.ai.banking.accounts.repository.AccountLedgerEntryRepository;
import com.ai.banking.accounts.repository.AccountRepository;
import com.ai.banking.accounts.repository.CustomerRepository;
import com.ai.banking.accounts.service.AccountService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AccountServiceImpl implements AccountService {

    private static final String DEFAULT_CURRENCY = "INR";
    private static final BigDecimal DEFAULT_DAILY_LIMIT = new BigDecimal("100000.00");
    private static final String DEFAULT_BLOCK_REASON = "Fraud activity";

    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final AccountHoldRepository holdRepository;
    private final AccountLedgerEntryRepository ledgerRepository;

    public AccountServiceImpl(
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            AccountHoldRepository holdRepository,
            AccountLedgerEntryRepository ledgerRepository) {
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.holdRepository = holdRepository;
        this.ledgerRepository = ledgerRepository;
    }

    @Override
    @Transactional
    public AccountResponse createAccount(CreateAccountRequest request) {
        Customer customer = new Customer();
        customer.setFullName(request.getFullName());
        customer.setEmail(request.getEmail());
        customer.setPhone(request.getPhone());
        customer = customerRepository.save(customer);

        Account account = new Account();
        account.setAccountNumber(generateAccountNumber());
        account.setCustomer(customer);
        account.setAccountType(request.getAccountType() == null ? AccountType.SAVINGS : request.getAccountType());
        account.setStatus(AccountStatus.ACTIVE);
        account.setCurrency(normalizeCurrency(request.getCurrency()));
        account.setBalance(request.getInitialBalance() == null ? BigDecimal.ZERO : request.getInitialBalance());
        account.setDailyTransactionLimit(
                request.getDailyTransactionLimit() == null ? DEFAULT_DAILY_LIMIT : request.getDailyTransactionLimit());

        return toResponse(accountRepository.save(account));
    }

    @Override
    public AccountResponse getAccountById(Long id) {
        return toResponse(findAccount(id));
    }

    @Override
    public AccountResponse getAccountByAccountNumber(String accountNumber) {
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
        return toResponse(account);
    }

    @Override
    public List<AccountResponse> getAllAccounts() {
        return accountRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Override
    public BalanceResponse getBalance(Long id) {
        Account account = findAccount(id);
        BigDecimal heldAmount = zeroIfNull(holdRepository.sumActiveHoldAmount(id));

        BalanceResponse response = new BalanceResponse();
        response.setAccountId(account.getId());
        response.setAccountNumber(account.getAccountNumber());
        response.setCurrency(account.getCurrency());
        response.setBalance(account.getBalance());
        response.setHeldAmount(heldAmount);
        response.setAvailableBalance(account.getBalance().subtract(heldAmount));
        response.setStatus(account.getStatus());
        response.setAsOf(account.getUpdatedAt());
        return response;
    }

    @Override
    @Transactional
    public AccountResponse blockAccount(Long id, BlockAccountRequest request) {
        Account account = findAccount(id);
        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new AccountOperationException("Closed account cannot be blocked");
        }

        if (account.getStatus() == AccountStatus.ACTIVE) {
            account.setStatus(AccountStatus.BLOCKED);
            account.setBlockedAt(Instant.now());
        }

        String reason = request == null ? null : request.getReason();
        if (reason != null && !reason.isBlank()) {
            account.setBlockReason(reason.trim());
        } else if (account.getBlockReason() == null) {
            account.setBlockReason(DEFAULT_BLOCK_REASON);
        }

        return toResponse(accountRepository.save(account));
    }

    @Override
    @Transactional
    public AccountResponse unblockAccount(Long id) {
        Account account = findAccount(id);
        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new AccountOperationException("Closed account cannot be unblocked");
        }
        if (account.getStatus() == AccountStatus.ACTIVE) {
            return toResponse(account);
        }

        account.setStatus(AccountStatus.ACTIVE);
        account.setBlockReason(null);
        account.setBlockedAt(null);
        return toResponse(accountRepository.save(account));
    }

    @Override
    @Transactional
    public AccountResponse updateDailyTransactionLimit(Long id, UpdateAccountLimitRequest request) {
        Account account = findAccount(id);
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountOperationException(
                    "Daily transaction limit can only be changed for active accounts");
        }

        account.setDailyTransactionLimit(request.getDailyTransactionLimit());
        return toResponse(accountRepository.save(account));
    }

    @Override
    @Transactional
    public AccountResponse closeAccount(Long id) {
        Account account = findAccount(id);
        if (account.getStatus() == AccountStatus.CLOSED) {
            return toResponse(account);
        }
        if (account.getStatus() == AccountStatus.BLOCKED) {
            throw new AccountOperationException("Unblock the account before closing it");
        }
        if (zeroIfNull(holdRepository.sumActiveHoldAmount(id)).signum() > 0) {
            throw new AccountOperationException("Release active holds before closing the account");
        }
        if (account.getBalance().signum() > 0) {
            throw new AccountOperationException("Account balance must be zero before closing");
        }

        account.setStatus(AccountStatus.CLOSED);
        account.setClosedAt(Instant.now());
        return toResponse(accountRepository.save(account));
    }

    @Override
    @Transactional
    public HoldResponse createHold(Long accountId, CreateHoldRequest request) {
        String operationId = request.getOperationId().trim();
        String sagaId = request.getSagaId().trim();
        String currency = normalizeCurrency(request.getCurrency());

        Optional<AccountHold> existing = holdRepository.findByOperationId(operationId);
        if (existing.isPresent()) {
            validateHoldReplay(existing.get(), accountId, sagaId, request.getAmount(), currency);
            return toHoldResponse(existing.get());
        }

        Account account = findAccountForUpdate(accountId);
        requireActive(account, "Funds can only be held on active accounts");
        requireMatchingCurrency(account, currency);
        requireWithinDailyLimit(account, request.getAmount());

        BigDecimal availableBalance = account.getBalance()
                .subtract(zeroIfNull(holdRepository.sumActiveHoldAmount(accountId)));
        if (request.getAmount().compareTo(availableBalance) > 0) {
            throw new AccountOperationException("Insufficient available balance for hold");
        }

        AccountHold hold = new AccountHold();
        hold.setOperationId(operationId);
        hold.setSagaId(sagaId);
        hold.setAccount(account);
        hold.setAmount(request.getAmount());
        hold.setCurrency(currency);
        hold.setStatus(HoldStatus.ACTIVE);
        hold.setReason(request.getReason());

        return toHoldResponse(holdRepository.save(hold));
    }

    @Override
    @Transactional
    public HoldResponse captureHold(Long accountId, Long holdId) {
        Account account = findAccount(accountId);
        AccountHold hold = findHold(accountId, holdId);

        if (hold.getStatus() == HoldStatus.CAPTURED) {
            return toHoldResponse(hold);
        }
        if (hold.getStatus() == HoldStatus.RELEASED) {
            throw new AccountOperationException("Released hold cannot be captured");
        }
        requireActive(account, "Funds can only be captured on active accounts");
        if (account.getBalance().compareTo(hold.getAmount()) < 0) {
            throw new AccountOperationException("Insufficient balance to capture hold");
        }

        BigDecimal balanceAfter = account.getBalance().subtract(hold.getAmount());
        account.setBalance(balanceAfter);
        accountRepository.save(account);

        hold.setStatus(HoldStatus.CAPTURED);
        hold.setCapturedAt(Instant.now());
        holdRepository.save(hold);
        recordLedgerEntry(hold, account, LedgerEntryType.DEBIT, balanceAfter, "capture:" + hold.getOperationId());

        return toHoldResponse(hold);
    }

    @Override
    @Transactional
    public HoldResponse releaseHold(Long accountId, Long holdId) {
        AccountHold hold = findHold(accountId, holdId);

        if (hold.getStatus() == HoldStatus.RELEASED) {
            return toHoldResponse(hold);
        }
        if (hold.getStatus() == HoldStatus.CAPTURED) {
            throw new AccountOperationException("Captured hold cannot be released");
        }

        hold.setStatus(HoldStatus.RELEASED);
        hold.setReleasedAt(Instant.now());
        return toHoldResponse(holdRepository.save(hold));
    }

    @Override
    public List<HoldResponse> getHolds(Long accountId) {
        findAccount(accountId);
        return holdRepository.findByAccount_IdOrderByCreatedAtDesc(accountId).stream()
                .map(this::toHoldResponse)
                .toList();
    }

    @Override
    @Transactional
    public CreditResponse creditAccount(Long accountId, CreditAccountRequest request) {
        String operationId = request.getOperationId().trim();
        String sagaId = request.getSagaId().trim();
        String currency = normalizeCurrency(request.getCurrency());

        Optional<AccountLedgerEntry> existing = ledgerRepository.findByOperationId(operationId);
        if (existing.isPresent()) {
            validateCreditReplay(existing.get(), accountId, sagaId, request.getAmount(), currency);
            return toCreditResponse(existing.get(), existing.get().getCreatedAt());
        }

        Account account = findAccount(accountId);
        requireActive(account, "Funds can only be credited to active accounts");
        requireMatchingCurrency(account, currency);

        BigDecimal balanceAfter = account.getBalance().add(request.getAmount());
        account.setBalance(balanceAfter);
        accountRepository.save(account);

        AccountLedgerEntry entry = new AccountLedgerEntry();
        entry.setOperationId(operationId);
        entry.setSagaId(sagaId);
        entry.setAccount(account);
        entry.setEntryType(LedgerEntryType.CREDIT);
        entry.setAmount(request.getAmount());
        entry.setCurrency(currency);
        entry.setBalanceAfter(balanceAfter);
        entry.setDescription(request.getReason());

        return toCreditResponse(ledgerRepository.save(entry), Instant.now());
    }

    private void recordLedgerEntry(
            AccountHold hold,
            Account account,
            LedgerEntryType entryType,
            BigDecimal balanceAfter,
            String operationId) {
        if (ledgerRepository.findByOperationId(operationId).isPresent()) {
            return;
        }

        AccountLedgerEntry entry = new AccountLedgerEntry();
        entry.setOperationId(operationId);
        entry.setSagaId(hold.getSagaId());
        entry.setAccount(account);
        entry.setHold(hold);
        entry.setEntryType(entryType);
        entry.setAmount(hold.getAmount());
        entry.setCurrency(hold.getCurrency());
        entry.setBalanceAfter(balanceAfter);
        entry.setDescription(hold.getReason());
        ledgerRepository.save(entry);
    }

    private void requireWithinDailyLimit(Account account, BigDecimal amount) {
        Instant startOfDay = LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
        BigDecimal debitsToday = zeroIfNull(ledgerRepository.sumDebitsCreatedAfter(account.getId(), startOfDay));
        BigDecimal holdsToday = zeroIfNull(
                holdRepository.sumActiveHoldAmountCreatedAfter(account.getId(), startOfDay));

        BigDecimal totalOutgoing = debitsToday.add(holdsToday).add(amount);
        if (totalOutgoing.compareTo(account.getDailyTransactionLimit()) > 0) {
            throw new AccountOperationException("Transaction exceeds the daily transaction limit");
        }
    }

    private void requireActive(Account account, String message) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountOperationException(message);
        }
    }

    private void requireMatchingCurrency(Account account, String currency) {
        if (!account.getCurrency().equalsIgnoreCase(currency)) {
            throw new AccountOperationException("Currency does not match the account currency");
        }
    }

    private void validateHoldReplay(
            AccountHold hold,
            Long accountId,
            String sagaId,
            BigDecimal amount,
            String currency) {
        boolean matches = hold.getAccount().getId().equals(accountId)
                && hold.getSagaId().equals(sagaId)
                && hold.getAmount().compareTo(amount) == 0
                && hold.getCurrency().equals(currency);
        if (!matches) {
            throw new AccountOperationException(
                    "operationId was already used with different hold parameters");
        }
    }

    private void validateCreditReplay(
            AccountLedgerEntry entry,
            Long accountId,
            String sagaId,
            BigDecimal amount,
            String currency) {
        boolean matches = entry.getAccount().getId().equals(accountId)
                && entry.getSagaId().equals(sagaId)
                && entry.getAmount().compareTo(amount) == 0
                && entry.getCurrency().equals(currency);
        if (!matches) {
            throw new AccountOperationException(
                    "operationId was already used with different credit parameters");
        }
    }

    private Account findAccount(Long id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }

    private Account findAccountForUpdate(Long id) {
        return accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new AccountNotFoundException(id));
    }

    private AccountHold findHold(Long accountId, Long holdId) {
        return holdRepository.findByIdAndAccountId(holdId, accountId)
                .orElseThrow(() -> new AccountHoldNotFoundException(holdId));
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private String generateAccountNumber() {
        return "ACC" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 12)
                .toUpperCase(Locale.ROOT);
    }

    private String normalizeCurrency(String currency) {
        return currency == null || currency.isBlank()
                ? DEFAULT_CURRENCY
                : currency.trim().toUpperCase(Locale.ROOT);
    }

    private AccountResponse toResponse(Account account) {
        AccountResponse response = new AccountResponse();
        response.setId(account.getId());
        response.setAccountNumber(account.getAccountNumber());
        response.setAccountType(account.getAccountType());
        response.setStatus(account.getStatus());
        response.setCurrency(account.getCurrency());
        response.setBalance(account.getBalance());
        response.setDailyTransactionLimit(account.getDailyTransactionLimit());
        response.setCreatedAt(account.getCreatedAt());
        response.setUpdatedAt(account.getUpdatedAt());
        response.setBlockReason(account.getBlockReason());
        response.setBlockedAt(account.getBlockedAt());
        response.setClosedAt(account.getClosedAt());
        response.setCustomer(toResponse(account.getCustomer()));
        return response;
    }

    private CustomerResponse toResponse(Customer customer) {
        CustomerResponse response = new CustomerResponse();
        response.setId(customer.getId());
        response.setFullName(customer.getFullName());
        response.setEmail(customer.getEmail());
        response.setPhone(customer.getPhone());
        return response;
    }

    private HoldResponse toHoldResponse(AccountHold hold) {
        HoldResponse response = new HoldResponse();
        response.setHoldId(hold.getId());
        response.setOperationId(hold.getOperationId());
        response.setSagaId(hold.getSagaId());
        response.setAccountId(hold.getAccount().getId());
        response.setAccountNumber(hold.getAccount().getAccountNumber());
        response.setAmount(hold.getAmount());
        response.setCurrency(hold.getCurrency());
        response.setStatus(hold.getStatus());
        response.setReason(hold.getReason());
        response.setCreatedAt(hold.getCreatedAt());
        response.setCapturedAt(hold.getCapturedAt());
        response.setReleasedAt(hold.getReleasedAt());
        return response;
    }

    private CreditResponse toCreditResponse(AccountLedgerEntry entry, Instant creditedAt) {
        CreditResponse response = new CreditResponse();
        response.setOperationId(entry.getOperationId());
        response.setSagaId(entry.getSagaId());
        response.setAccountId(entry.getAccount().getId());
        response.setAmount(entry.getAmount());
        response.setCurrency(entry.getCurrency());
        response.setBalance(entry.getBalanceAfter());
        response.setCreditedAt(creditedAt);
        return response;
    }
}
