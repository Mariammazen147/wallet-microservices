package com.mariam.wallet.transfer.domain;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findBySenderIdAndIdempotencyKey(Long senderId, String idempotencyKey);

    /** Total the sender has sent (or is sending) since a point in time; FAILED transfers do not count. */
    @Query("""
            select coalesce(sum(t.amount), 0) from Transfer t
            where t.senderId = :senderId and t.currency = :currency
              and t.status in :statuses and t.createdAt >= :since
            """)
    BigDecimal sumSentSince(@Param("senderId") Long senderId, @Param("currency") CurrencyCode currency,
                            @Param("statuses") Collection<TransferStatus> statuses, @Param("since") Instant since);

    @Query("""
            select t from Transfer t
            where t.senderId = :userId or t.receiverId = :userId
            order by t.createdAt desc
            """)
    List<Transfer> findForUser(@Param("userId") Long userId, Pageable pageable);

    List<Transfer> findByStatusAndUpdatedAtBefore(TransferStatus status, Instant before, Pageable pageable);
}
