package com.ai.banking.accounts.repository;

import com.ai.banking.accounts.entity.AccountHold;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountHoldRepository extends JpaRepository<AccountHold, Long> {

    Optional<AccountHold> findByOperationId(String operationId);

    Optional<AccountHold> findByIdAndAccountId(Long id, Long accountId);

    List<AccountHold> findByAccount_IdOrderByCreatedAtDesc(Long accountId);

    @Query("""
            select coalesce(sum(h.amount), 0)
            from AccountHold h
            where h.account.id = :accountId
              and h.status = com.ai.banking.accounts.enums.HoldStatus.ACTIVE
            """)
    BigDecimal sumActiveHoldAmount(@Param("accountId") Long accountId);

    @Query("""
            select coalesce(sum(h.amount), 0)
            from AccountHold h
            where h.account.id = :accountId
              and h.status = com.ai.banking.accounts.enums.HoldStatus.ACTIVE
              and h.createdAt >= :since
            """)
    BigDecimal sumActiveHoldAmountCreatedAfter(
            @Param("accountId") Long accountId,
            @Param("since") Instant since);
}
