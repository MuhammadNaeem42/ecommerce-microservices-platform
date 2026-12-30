package com.dosh.ecommerce.financeservice.repository;

import com.dosh.ecommerce.financeservice.entity.EntryType;
import com.dosh.ecommerce.financeservice.entity.LedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    /** [sourceKey, type, sum] of a package's entries: what has been posted for each of its figures so far. */
    @Query("select e.sourceKey, e.type, sum(e.amountCents) from LedgerEntry e where e.packageId = :pkg group by e.sourceKey, e.type")
    List<Object[]> sumsBySourceKey(@Param("pkg") Long packageId);

    @Query("select coalesce(sum(e.amountCents), 0) from LedgerEntry e where e.sellerId = :seller")
    long total(@Param("seller") Long sellerId);

    /** What can be paid out: entries of settled packages, and those of no package (adjustments, payouts). */
    @Query("""
            select coalesce(sum(e.amountCents), 0) from LedgerEntry e left join SellerPackage p on p.subOrderId = e.packageId
            where e.sellerId = :seller and (e.packageId is null or (p.held = false and p.settlesAt <= :now))""")
    long available(@Param("seller") Long sellerId, @Param("now") Instant now);

    /** [sellerId, total, available] for every shop with entries. */
    @Query("""
            select e.sellerId, sum(e.amountCents),
                   sum(case when e.packageId is null or (p.held = false and p.settlesAt <= :now) then e.amountCents else 0 end)
            from LedgerEntry e left join SellerPackage p on p.subOrderId = e.packageId
            group by e.sellerId""")
    List<Object[]> balances(@Param("now") Instant now);

    Page<LedgerEntry> findBySellerIdOrderByCreatedAtDescIdDesc(Long sellerId, Pageable pageable);

    Page<LedgerEntry> findBySellerIdAndTypeInOrderByCreatedAtDescIdDesc(Long sellerId, Collection<EntryType> types, Pageable pageable);

    List<LedgerEntry> findBySellerIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAscIdAsc(
            Long sellerId, Instant from, Instant to);

    @Query("select coalesce(sum(e.amountCents), 0) from LedgerEntry e where e.sellerId = :seller and e.createdAt < :before")
    long balanceBefore(@Param("seller") Long sellerId, @Param("before") Instant before);

    /** Sum of entries of some types booked since a moment, across all shops (the store's commission, for example). */
    @Query("select coalesce(sum(e.amountCents), 0) from LedgerEntry e where e.type in :types and e.createdAt >= :since")
    long sumSince(@Param("types") Collection<EntryType> types, @Param("since") Instant since);
}
