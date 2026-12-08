package com.ai.banking.transactions.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ai.banking.transactions.dto.CreateTransferRequest;
import com.ai.banking.transactions.dto.TransferResponse;
import com.ai.banking.transactions.enums.TransferStatus;
import com.ai.banking.transactions.exceptions.GlobalExceptionHandler;
import com.ai.banking.transactions.exceptions.InvalidTransferException;
import com.ai.banking.transactions.exceptions.TransferNotFoundException;
import com.ai.banking.transactions.exceptions.TransferOperationException;
import com.ai.banking.transactions.service.TransferService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class TransferControllerTest {

    private TransferService transferService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        transferService = mock(TransferService.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new TransferController(transferService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createTransferReturnsCreatedSaga() throws Exception {
        TransferResponse response = sampleResponse();
        when(transferService.initiateTransfer(eq("key-1"), any(CreateTransferRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 1,
                                  "toAccountId": 2,
                                  "amount": 150.00,
                                  "currency": "INR",
                                  "description": "Transfer to ACC-DEMO-2"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.sagaId").value("saga-7"))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.holdId").value(100))
                .andExpect(jsonPath("$.amount").value(150.00));
    }

    @Test
    void createTransferRequiresIdempotencyKey() throws Exception {
        when(transferService.initiateTransfer(eq(null), any(CreateTransferRequest.class)))
                .thenThrow(new InvalidTransferException("Idempotency-Key header is required"));

        mockMvc.perform(post("/api/transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 1,
                                  "toAccountId": 2,
                                  "amount": 150.00,
                                  "currency": "INR"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Idempotency-Key header is required"));
    }

    @Test
    void createTransferValidatesRequest() throws Exception {
        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 1,
                                  "toAccountId": 2,
                                  "amount": 0
                                }
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createTransferRejectsReusedKeyWithDifferentParameters() throws Exception {
        when(transferService.initiateTransfer(eq("key-1"), any(CreateTransferRequest.class)))
                .thenThrow(new TransferOperationException(
                        "Idempotency key 'key-1' was already used for a different transfer"));

        mockMvc.perform(post("/api/transfers")
                        .header("Idempotency-Key", "key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "fromAccountId": 1,
                                  "toAccountId": 2,
                                  "amount": 150.00
                                }
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void getTransferReturnsNotFoundForUnknownId() throws Exception {
        when(transferService.getTransfer(99L)).thenThrow(new TransferNotFoundException(99L));

        mockMvc.perform(get("/api/transfers/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Transfer not found: 99"));
    }

    @Test
    void getTransferBySagaIdReturnsTransfer() throws Exception {
        when(transferService.getTransferBySagaId("saga-7")).thenReturn(sampleResponse());

        mockMvc.perform(get("/api/transfers/saga/saga-7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sagaId").value("saga-7"));
    }

    @Test
    void listTransfersCanFilterByStatus() throws Exception {
        when(transferService.getTransfers(TransferStatus.FAILED))
                .thenReturn(List.of(sampleResponse()));

        mockMvc.perform(get("/api/transfers").param("status", "FAILED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sagaId").value("saga-7"));

        verify(transferService).getTransfers(TransferStatus.FAILED);
    }

    @Test
    void listTransfersRejectsUnknownStatus() throws Exception {
        mockMvc.perform(get("/api/transfers").param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
    }

    private TransferResponse sampleResponse() {
        TransferResponse response = new TransferResponse();
        response.setId(7L);
        response.setSagaId("saga-7");
        response.setIdempotencyKey("key-1");
        response.setFromAccountId(1L);
        response.setToAccountId(2L);
        response.setAmount(new BigDecimal("150.00"));
        response.setCurrency("INR");
        response.setDescription("Transfer to ACC-DEMO-2");
        response.setStatus(TransferStatus.COMPLETED);
        response.setHoldId(100L);
        response.setCreatedAt(Instant.parse("2026-01-01T10:00:00Z"));
        response.setUpdatedAt(Instant.parse("2026-01-01T10:00:01Z"));
        response.setCompletedAt(Instant.parse("2026-01-01T10:00:01Z"));
        return response;
    }
}
