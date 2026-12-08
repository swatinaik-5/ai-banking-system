package com.ai.banking.accounts.repository;

import com.ai.banking.accounts.entity.AccountLedgerEntry;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountLedgerEntryRepository extends JpaRepository<AccountLedgerEntry, Long> {

    Optional<AccountLedgerEntry> findByOperationId(String operationId);

    @Query("""
            select coalesce(sum(e.amount), 0)
            from AccountLedgerEntry e
            where e.account.id = :accountId
              and e.entryType = com.ai.banking.accounts.enums.LedgerEntryType.DEBIT
              and e.createdAt >= :since
            """)
    BigDecimal sumDebitsCreatedAfter(
            @Param("accountId") Long accountId,
            @Param("since") Instant since);
}
