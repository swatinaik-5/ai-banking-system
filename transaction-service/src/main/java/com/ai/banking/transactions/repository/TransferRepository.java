package com.ai.banking.transactions.repository;

import com.ai.banking.transactions.entity.Transfer;
import com.ai.banking.transactions.enums.TransferStatus;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransferRepository extends JpaRepository<Transfer, Long> {

    Optional<Transfer> findByIdempotencyKey(String idempotencyKey);

    Optional<Transfer> findBySagaId(String sagaId);

    List<Transfer> findAllByOrderByCreatedAtDesc();

    List<Transfer> findByStatusOrderByCreatedAtDesc(TransferStatus status);
}
