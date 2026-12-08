package com.ai.banking.transactions.service;

import com.ai.banking.transactions.dto.CreateTransferRequest;
import com.ai.banking.transactions.dto.TransferResponse;
import com.ai.banking.transactions.enums.TransferStatus;
import java.util.List;

public interface TransferService {

    TransferResponse initiateTransfer(String idempotencyKey, CreateTransferRequest request);

    TransferResponse getTransfer(Long id);

    TransferResponse getTransferBySagaId(String sagaId);

    List<TransferResponse> getTransfers(TransferStatus status);
}
