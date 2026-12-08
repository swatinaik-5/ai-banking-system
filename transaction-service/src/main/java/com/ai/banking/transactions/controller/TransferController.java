package com.ai.banking.transactions.controller;

import com.ai.banking.transactions.dto.CreateTransferRequest;
import com.ai.banking.transactions.dto.TransferResponse;
import com.ai.banking.transactions.enums.TransferStatus;
import com.ai.banking.transactions.service.TransferService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/transfers")
public class TransferController {

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    public ResponseEntity<TransferResponse> initiateTransfer(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateTransferRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(transferService.initiateTransfer(idempotencyKey, request));
    }

    @GetMapping("/{id}")
    public ResponseEntity<TransferResponse> getTransfer(@PathVariable Long id) {
        return ResponseEntity.ok(transferService.getTransfer(id));
    }

    @GetMapping("/saga/{sagaId}")
    public ResponseEntity<TransferResponse> getTransferBySagaId(@PathVariable String sagaId) {
        return ResponseEntity.ok(transferService.getTransferBySagaId(sagaId));
    }

    @GetMapping
    public ResponseEntity<List<TransferResponse>> getTransfers(
            @RequestParam(required = false) TransferStatus status) {
        return ResponseEntity.ok(transferService.getTransfers(status));
    }
}
