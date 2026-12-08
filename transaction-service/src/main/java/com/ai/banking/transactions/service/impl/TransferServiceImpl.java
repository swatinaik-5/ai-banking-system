package com.ai.banking.transactions.service.impl;

import com.ai.banking.transactions.client.AccountServiceClient;
import com.ai.banking.transactions.client.dto.AccountHoldView;
import com.ai.banking.transactions.client.dto.CreditCommand;
import com.ai.banking.transactions.client.dto.HoldCommand;
import com.ai.banking.transactions.dto.CreateTransferRequest;
import com.ai.banking.transactions.dto.TransferResponse;
import com.ai.banking.transactions.entity.Transfer;
import com.ai.banking.transactions.enums.TransferStatus;
import com.ai.banking.transactions.exceptions.AccountServiceException;
import com.ai.banking.transactions.exceptions.InvalidTransferException;
import com.ai.banking.transactions.exceptions.TransferNotFoundException;
import com.ai.banking.transactions.exceptions.TransferOperationException;
import com.ai.banking.transactions.repository.TransferRepository;
import com.ai.banking.transactions.service.TransferService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Synchronous, persisted saga orchestrator for account-to-account transfers.
 *
 * <p>Steps: reserve funds on the source account (hold), capture the hold
 * (debit), then credit the destination. Each step is idempotent on its own
 * operationId, so a retried saga cannot move money twice. Failures trigger a
 * compensating action; ambiguous transport failures are parked in
 * {@link TransferStatus#REQUIRES_REVIEW} instead of guessing.
 */
@Service
public class TransferServiceImpl implements TransferService {

    private static final Logger log = LoggerFactory.getLogger(TransferServiceImpl.class);

    private static final String DEFAULT_CURRENCY = "INR";
    private static final int MAX_IDEMPOTENCY_KEY = 100;
    private static final int MAX_REASON = 255;
    private static final int MAX_FAILURE_REASON = 500;

    private final TransferRepository transferRepository;
    private final AccountServiceClient accountServiceClient;

    public TransferServiceImpl(
            TransferRepository transferRepository,
            AccountServiceClient accountServiceClient) {
        this.transferRepository = transferRepository;
        this.accountServiceClient = accountServiceClient;
    }

    @Override
    public TransferResponse initiateTransfer(String idempotencyKey, CreateTransferRequest request) {
        String key = normalizeIdempotencyKey(idempotencyKey);
        String currency = normalizeCurrency(request.getCurrency());
        validateAccountPair(request);

        Optional<Transfer> existing = transferRepository.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            Transfer transfer = existing.get();
            ensureSameRequest(transfer, request, currency);
            log.info("Replaying transfer {} for idempotency key {}", transfer.getSagaId(), key);
            return toResponse(transfer);
        }

        Transfer transfer = new Transfer();
        transfer.setSagaId(UUID.randomUUID().toString());
        transfer.setIdempotencyKey(key);
        transfer.setFromAccountId(request.getFromAccountId());
        transfer.setToAccountId(request.getToAccountId());
        transfer.setAmount(request.getAmount().setScale(2, RoundingMode.UNNECESSARY));
        transfer.setCurrency(currency);
        transfer.setDescription(request.getDescription());
        transfer.setStatus(TransferStatus.PENDING);

        return toResponse(executeSaga(transferRepository.save(transfer)));
    }

    @Override
    public TransferResponse getTransfer(Long id) {
        return toResponse(transferRepository.findById(id)
                .orElseThrow(() -> new TransferNotFoundException(id)));
    }

    @Override
    public TransferResponse getTransferBySagaId(String sagaId) {
        return toResponse(transferRepository.findBySagaId(sagaId)
                .orElseThrow(() -> new TransferNotFoundException(sagaId)));
    }

    @Override
    public List<TransferResponse> getTransfers(TransferStatus status) {
        List<Transfer> transfers = status == null
                ? transferRepository.findAllByOrderByCreatedAtDesc()
                : transferRepository.findByStatusOrderByCreatedAtDesc(status);
        return transfers.stream().map(this::toResponse).toList();
    }

    private Transfer executeSaga(Transfer transfer) {
        String sagaId = transfer.getSagaId();
        Long fromAccountId = transfer.getFromAccountId();
        String reason = sagaReason(transfer);

        AccountHoldView hold;
        try {
            hold = accountServiceClient.createHold(
                    fromAccountId,
                    new HoldCommand(
                            operationId(sagaId, "hold"),
                            sagaId,
                            transfer.getAmount(),
                            transfer.getCurrency(),
                            reason));
        } catch (AccountServiceException ex) {
            log.warn("Transfer {} could not reserve funds: {}", sagaId, ex.getMessage());
            return finish(
                    transfer,
                    ex.isOutcomeUnknown() ? TransferStatus.REQUIRES_REVIEW : TransferStatus.FAILED,
                    "Could not reserve funds on source account: " + ex.getMessage());
        }

        transfer.setHoldId(hold.holdId());
        transfer = updateStatus(transfer, TransferStatus.FUNDS_RESERVED);

        try {
            accountServiceClient.captureHold(fromAccountId, hold.holdId());
        } catch (AccountServiceException ex) {
            log.warn("Transfer {} could not capture hold {}: {}", sagaId, hold.holdId(), ex.getMessage());
            String failure = "Could not debit source account: " + ex.getMessage();
            if (ex.isOutcomeUnknown()) {
                return finish(transfer, TransferStatus.REQUIRES_REVIEW, failure);
            }
            transfer = updateStatus(transfer, TransferStatus.COMPENSATING);
            try {
                accountServiceClient.releaseHold(fromAccountId, hold.holdId());
            } catch (AccountServiceException compensationEx) {
                return finish(
                        transfer,
                        TransferStatus.REQUIRES_REVIEW,
                        failure + " Compensation failed: " + compensationEx.getMessage());
            }
            return finish(transfer, TransferStatus.FAILED, failure);
        }

        transfer = updateStatus(transfer, TransferStatus.SOURCE_DEBITED);

        try {
            accountServiceClient.credit(
                    transfer.getToAccountId(),
                    new CreditCommand(
                            operationId(sagaId, "credit"),
                            sagaId,
                            transfer.getAmount(),
                            transfer.getCurrency(),
                            reason));
        } catch (AccountServiceException ex) {
            log.warn("Transfer {} could not credit destination: {}", sagaId, ex.getMessage());
            String failure = "Could not credit destination account: " + ex.getMessage();
            if (ex.isOutcomeUnknown()) {
                return finish(transfer, TransferStatus.REQUIRES_REVIEW, failure);
            }
            transfer = updateStatus(transfer, TransferStatus.COMPENSATING);
            try {
                accountServiceClient.credit(
                        fromAccountId,
                        new CreditCommand(
                                operationId(sagaId, "refund"),
                                sagaId,
                                transfer.getAmount(),
                                transfer.getCurrency(),
                                truncate("Refund for failed transfer: " + reason, MAX_REASON)));
            } catch (AccountServiceException compensationEx) {
                return finish(
                        transfer,
                        TransferStatus.REQUIRES_REVIEW,
                        failure + " Refund to source failed: " + compensationEx.getMessage());
            }
            return finish(transfer, TransferStatus.FAILED, failure);
        }

        transfer.setCompletedAt(Instant.now());
        transfer.setFailureReason(null);
        transfer.setStatus(TransferStatus.COMPLETED);
        log.info("Transfer {} completed: {} {} from account {} to account {}",
                sagaId,
                transfer.getAmount(),
                transfer.getCurrency(),
                transfer.getFromAccountId(),
                transfer.getToAccountId());
        return transferRepository.save(transfer);
    }

    private Transfer updateStatus(Transfer transfer, TransferStatus status) {
        transfer.setStatus(status);
        return transferRepository.save(transfer);
    }

    private Transfer finish(Transfer transfer, TransferStatus status, String failureReason) {
        transfer.setStatus(status);
        transfer.setFailureReason(truncate(failureReason, MAX_FAILURE_REASON));
        transfer.setCompletedAt(Instant.now());
        return transferRepository.save(transfer);
    }

    private void validateAccountPair(CreateTransferRequest request) {
        if (request.getFromAccountId().equals(request.getToAccountId())) {
            throw new InvalidTransferException("Source and destination accounts must be different");
        }
    }

    private void ensureSameRequest(Transfer transfer, CreateTransferRequest request, String currency) {
        boolean same = transfer.getFromAccountId().equals(request.getFromAccountId())
                && transfer.getToAccountId().equals(request.getToAccountId())
                && transfer.getAmount().compareTo(request.getAmount()) == 0
                && transfer.getCurrency().equalsIgnoreCase(currency)
                && equalDescriptions(transfer.getDescription(), request.getDescription());
        if (!same) {
            throw new TransferOperationException(
                    "Idempotency key '" + transfer.getIdempotencyKey()
                            + "' was already used for a different transfer");
        }
    }

    private boolean equalDescriptions(String left, String right) {
        if (left == null) {
            return right == null;
        }
        return left.equals(right);
    }

    private String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new InvalidTransferException("Idempotency-Key header is required");
        }
        String key = idempotencyKey.trim();
        if (key.length() > MAX_IDEMPOTENCY_KEY) {
            throw new InvalidTransferException(
                    "Idempotency-Key must not exceed " + MAX_IDEMPOTENCY_KEY + " characters");
        }
        return key;
    }

    private String normalizeCurrency(String currency) {
        return currency == null || currency.isBlank()
                ? DEFAULT_CURRENCY
                : currency.trim().toUpperCase(Locale.ROOT);
    }

    private String sagaReason(Transfer transfer) {
        String reason = transfer.getDescription();
        if (reason == null || reason.isBlank()) {
            reason = "Transfer from account " + transfer.getFromAccountId()
                    + " to account " + transfer.getToAccountId();
        }
        return truncate(reason, MAX_REASON);
    }

    private String operationId(String sagaId, String step) {
        return "transfer:" + sagaId + ":" + step;
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private TransferResponse toResponse(Transfer transfer) {
        TransferResponse response = new TransferResponse();
        response.setId(transfer.getId());
        response.setSagaId(transfer.getSagaId());
        response.setIdempotencyKey(transfer.getIdempotencyKey());
        response.setFromAccountId(transfer.getFromAccountId());
        response.setToAccountId(transfer.getToAccountId());
        response.setAmount(transfer.getAmount());
        response.setCurrency(transfer.getCurrency());
        response.setDescription(transfer.getDescription());
        response.setStatus(transfer.getStatus());
        response.setHoldId(transfer.getHoldId());
        response.setFailureReason(transfer.getFailureReason());
        response.setCreatedAt(transfer.getCreatedAt());
        response.setUpdatedAt(transfer.getUpdatedAt());
        response.setCompletedAt(transfer.getCompletedAt());
        return response;
    }
}
