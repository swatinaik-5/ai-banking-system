package com.ai.banking.transactions.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ai.banking.transactions.client.AccountServiceClient;
import com.ai.banking.transactions.client.dto.AccountHoldView;
import com.ai.banking.transactions.client.dto.CreditCommand;
import com.ai.banking.transactions.client.dto.CreditView;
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
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TransferServiceImplTest {

    private TransferRepository transferRepository;
    private AccountServiceClient accountServiceClient;
    private TransferServiceImpl transferService;

    @BeforeEach
    void setUp() {
        transferRepository = mock(TransferRepository.class);
        accountServiceClient = mock(AccountServiceClient.class);
        transferService = new TransferServiceImpl(transferRepository, accountServiceClient);
        when(transferRepository.findByIdempotencyKey(anyString())).thenReturn(Optional.empty());
        when(transferRepository.save(any(Transfer.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void completesSagaByReservingCapturingAndCrediting() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class))).thenReturn(activeHold());
        when(accountServiceClient.captureHold(1L, 100L)).thenReturn(capturedHold());
        when(accountServiceClient.credit(eq(2L), any(CreditCommand.class))).thenReturn(creditView(2L));

        TransferResponse response = transferService.initiateTransfer("key-1", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.COMPLETED, response.getStatus());
        assertNotNull(response.getSagaId());
        assertEquals(100L, response.getHoldId());
        assertNotNull(response.getCompletedAt());
        assertNull(response.getFailureReason());

        ArgumentCaptor<HoldCommand> hold = ArgumentCaptor.forClass(HoldCommand.class);
        verify(accountServiceClient).createHold(eq(1L), hold.capture());
        assertEquals("transfer:" + response.getSagaId() + ":hold", hold.getValue().operationId());
        assertEquals(response.getSagaId(), hold.getValue().sagaId());
        assertEquals(new BigDecimal("150.00"), hold.getValue().amount());

        ArgumentCaptor<CreditCommand> credit = ArgumentCaptor.forClass(CreditCommand.class);
        verify(accountServiceClient).credit(eq(2L), credit.capture());
        assertEquals("transfer:" + response.getSagaId() + ":credit", credit.getValue().operationId());
        assertEquals(response.getSagaId(), credit.getValue().sagaId());

        verify(accountServiceClient, never()).releaseHold(anyLong(), anyLong());
        verify(transferRepository, times(4)).save(any(Transfer.class));
    }

    @Test
    void holdRejectionFailsTransferWithoutCallingFurtherSteps() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class)))
                .thenThrow(new AccountServiceException("Insufficient available balance for hold", false, null));

        TransferResponse response = transferService.initiateTransfer("key-2", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.FAILED, response.getStatus());
        assertTrue(response.getFailureReason().contains("Could not reserve funds"));
        assertNull(response.getHoldId());
        assertNotNull(response.getCompletedAt());
        verify(accountServiceClient, never()).captureHold(anyLong(), anyLong());
        verify(accountServiceClient, never()).credit(anyLong(), any(CreditCommand.class));
    }

    @Test
    void holdTransportFailureIsParkedForReview() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class)))
                .thenThrow(new AccountServiceException("Read timed out", true, null));

        TransferResponse response = transferService.initiateTransfer("key-3", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.REQUIRES_REVIEW, response.getStatus());
        verify(accountServiceClient, never()).captureHold(anyLong(), anyLong());
    }

    @Test
    void captureRejectionReleasesHoldAndFailsTransfer() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class))).thenReturn(activeHold());
        when(accountServiceClient.captureHold(1L, 100L))
                .thenThrow(new AccountServiceException("Released hold cannot be captured", false, null));
        List<TransferStatus> savedStatuses = captureSavedStatuses();

        TransferResponse response = transferService.initiateTransfer("key-4", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.FAILED, response.getStatus());
        assertTrue(response.getFailureReason().contains("Could not debit source account"));
        assertTrue(savedStatuses.contains(TransferStatus.COMPENSATING));
        verify(accountServiceClient).releaseHold(1L, 100L);
        verify(accountServiceClient, never()).credit(anyLong(), any(CreditCommand.class));
    }

    @Test
    void captureTransportFailureRequiresReviewWithoutReleasing() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class))).thenReturn(activeHold());
        when(accountServiceClient.captureHold(1L, 100L))
                .thenThrow(new AccountServiceException("Connection reset", true, null));

        TransferResponse response = transferService.initiateTransfer("key-5", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.REQUIRES_REVIEW, response.getStatus());
        verify(accountServiceClient, never()).releaseHold(anyLong(), anyLong());
    }

    @Test
    void creditRejectionRefundsSourceAndFailsTransfer() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class))).thenReturn(activeHold());
        when(accountServiceClient.captureHold(1L, 100L)).thenReturn(capturedHold());
        when(accountServiceClient.credit(eq(2L), any(CreditCommand.class)))
                .thenThrow(new AccountServiceException("Destination account is blocked", false, null));
        when(accountServiceClient.credit(eq(1L), any(CreditCommand.class))).thenReturn(creditView(1L));
        List<TransferStatus> savedStatuses = captureSavedStatuses();

        TransferResponse response = transferService.initiateTransfer("key-6", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.FAILED, response.getStatus());
        assertTrue(response.getFailureReason().contains("Could not credit destination"));
        assertTrue(savedStatuses.contains(TransferStatus.COMPENSATING));

        ArgumentCaptor<CreditCommand> credits = ArgumentCaptor.forClass(CreditCommand.class);
        verify(accountServiceClient, times(2)).credit(anyLong(), credits.capture());
        CreditCommand refund = credits.getAllValues().get(1);
        assertEquals("transfer:" + response.getSagaId() + ":refund", refund.operationId());
        assertEquals(response.getSagaId(), refund.sagaId());
    }

    @Test
    void failedRefundLeavesTransferForReview() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class))).thenReturn(activeHold());
        when(accountServiceClient.captureHold(1L, 100L)).thenReturn(capturedHold());
        when(accountServiceClient.credit(anyLong(), any(CreditCommand.class)))
                .thenThrow(new AccountServiceException("account-service unavailable", false, null));

        TransferResponse response = transferService.initiateTransfer("key-7", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.REQUIRES_REVIEW, response.getStatus());
        assertTrue(response.getFailureReason().contains("Refund to source failed"));
    }

    @Test
    void ambiguousCreditFailureDoesNotGuessAndRequiresReview() {
        when(accountServiceClient.createHold(eq(1L), any(HoldCommand.class))).thenReturn(activeHold());
        when(accountServiceClient.captureHold(1L, 100L)).thenReturn(capturedHold());
        when(accountServiceClient.credit(anyLong(), any(CreditCommand.class)))
                .thenThrow(new AccountServiceException("Read timed out", true, null));

        TransferResponse response = transferService.initiateTransfer("key-8", request(1L, 2L, "150.00"));

        assertEquals(TransferStatus.REQUIRES_REVIEW, response.getStatus());
        verify(accountServiceClient, times(1)).credit(anyLong(), any(CreditCommand.class));
    }

    @Test
    void replayReturnsExistingTransferWithoutCallingAccountService() {
        Transfer existing = existingTransfer("key-9", TransferStatus.COMPLETED, "150.00");
        existing.setId(42L);
        when(transferRepository.findByIdempotencyKey("key-9")).thenReturn(Optional.of(existing));

        TransferResponse response = transferService.initiateTransfer("key-9", request(1L, 2L, "150.00"));

        assertEquals(42L, response.getId());
        assertEquals(TransferStatus.COMPLETED, response.getStatus());
        verify(accountServiceClient, never()).createHold(anyLong(), any(HoldCommand.class));
        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void replayWithDifferentParametersIsRejected() {
        when(transferRepository.findByIdempotencyKey("key-10"))
                .thenReturn(Optional.of(existingTransfer("key-10", TransferStatus.COMPLETED, "100.00")));

        assertThrows(
                TransferOperationException.class,
                () -> transferService.initiateTransfer("key-10", request(1L, 2L, "150.00")));

        verify(accountServiceClient, never()).createHold(anyLong(), any(HoldCommand.class));
    }

    @Test
    void sameSourceAndDestinationIsRejected() {
        assertThrows(
                InvalidTransferException.class,
                () -> transferService.initiateTransfer("key-11", request(1L, 1L, "150.00")));

        verify(transferRepository, never()).save(any(Transfer.class));
    }

    @Test
    void missingIdempotencyKeyIsRejected() {
        assertThrows(
                InvalidTransferException.class,
                () -> transferService.initiateTransfer("  ", request(1L, 2L, "150.00")));
    }

    @Test
    void unknownTransferIsNotFound() {
        when(transferRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(TransferNotFoundException.class, () -> transferService.getTransfer(99L));
    }

    @Test
    void transfersCanBeFilteredByStatus() {
        when(transferRepository.findByStatusOrderByCreatedAtDesc(TransferStatus.FAILED))
                .thenReturn(List.of(existingTransfer("key-12", TransferStatus.FAILED, "10.00")));

        List<TransferResponse> transfers = transferService.getTransfers(TransferStatus.FAILED);

        assertEquals(1, transfers.size());
        assertEquals(TransferStatus.FAILED, transfers.get(0).getStatus());
    }

    private List<TransferStatus> captureSavedStatuses() {
        List<TransferStatus> statuses = new ArrayList<>();
        when(transferRepository.save(any(Transfer.class))).thenAnswer(invocation -> {
            Transfer transfer = invocation.getArgument(0);
            statuses.add(transfer.getStatus());
            return transfer;
        });
        return statuses;
    }

    private CreateTransferRequest request(Long fromAccountId, Long toAccountId, String amount) {
        CreateTransferRequest request = new CreateTransferRequest();
        request.setFromAccountId(fromAccountId);
        request.setToAccountId(toAccountId);
        request.setAmount(new BigDecimal(amount));
        request.setCurrency("INR");
        request.setDescription("Transfer to ACC-DEMO-2");
        return request;
    }

    private Transfer existingTransfer(String idempotencyKey, TransferStatus status, String amount) {
        Transfer transfer = new Transfer();
        transfer.setId(1L);
        transfer.setSagaId("saga-" + idempotencyKey);
        transfer.setIdempotencyKey(idempotencyKey);
        transfer.setFromAccountId(1L);
        transfer.setToAccountId(2L);
        transfer.setAmount(new BigDecimal(amount));
        transfer.setCurrency("INR");
        transfer.setDescription("Transfer to ACC-DEMO-2");
        transfer.setStatus(status);
        return transfer;
    }

    private AccountHoldView activeHold() {
        return new AccountHoldView(100L, "operation", "saga", 1L, new BigDecimal("150.00"), "INR", "ACTIVE", null, null);
    }

    private AccountHoldView capturedHold() {
        return new AccountHoldView(
                100L, "operation", "saga", 1L, new BigDecimal("150.00"), "INR", "CAPTURED", Instant.now(), null);
    }

    private CreditView creditView(Long accountId) {
        return new CreditView(
                "operation", "saga", accountId, new BigDecimal("150.00"), "INR",
                new BigDecimal("650.00"), Instant.now());
    }
}
