package com.dosh.ecommerce.financeservice.repository;

import com.dosh.ecommerce.financeservice.entity.Payout;
import com.dosh.ecommerce.financeservice.entity.PayoutStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PayoutRepository extends JpaRepository<Payout, Long> {

    Optional<Payout> findFirstBySellerIdAndStatus(Long sellerId, PayoutStatus status);

    Page<Payout> findBySellerIdOrderByRequestedAtDescIdDesc(Long sellerId, Pageable pageable);

    Page<Payout> findByStatusOrderByRequestedAtAscIdAsc(PayoutStatus status, Pageable pageable);

    Page<Payout> findAllByOrderByRequestedAtDescIdDesc(Pageable pageable);

    long countByStatus(PayoutStatus status);

    @Query("select coalesce(sum(p.amountCents), 0) from Payout p where p.status = :status")
    long sumByStatus(@Param("status") PayoutStatus status);

    @Query("select coalesce(sum(p.amountCents), 0) from Payout p where p.sellerId = :seller and p.status = :status")
    long sumBySellerAndStatus(@Param("seller") Long sellerId, @Param("status") PayoutStatus status);

    @Query("select coalesce(sum(p.amountCents), 0) from Payout p where p.status = 'PAID' and p.decidedAt >= :since")
    long paidSince(@Param("since") Instant since);

    List<Payout> findByEmailPendingTrueOrderByIdAsc(Pageable pageable);

    /** Records the emails sent; only if nobody changed the payout meanwhile (it is looked at again otherwise). */
    @Modifying
    @Transactional
    @Query("update Payout p set p.emailed = :emailed, p.emailPending = :pending where p.id = :id and p.version = :version")
    int markEmailed(@Param("id") Long id, @Param("version") long version, @Param("emailed") String emailed,
                    @Param("pending") boolean pending);
}
