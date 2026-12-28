package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.StockAlert;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface StockAlertRepository extends JpaRepository<StockAlert, Long> {

    Optional<StockAlert> findByProductIdAndVariantKeyAndEmail(Long productId, long variantKey, String email);

    long countByEmailAndNotifiedAtIsNull(String email);

    long countByProductIdAndNotifiedAtIsNull(Long productId);

    /** Waiting alerts whose product (or colour/size) is on sale and in stock again. */
    @Query("""
            select a.id from StockAlert a, Product p
            where a.notifiedAt is null and p.id = a.productId and p.active = true and p.stock > 0
              and (a.variantId is null
                   or exists (select v.id from ProductVariant v where v.id = a.variantId and v.product = p and v.stock > 0))
            order by a.id
            """)
    List<Long> findDueIds(Pageable pageable);

    /** Alerts for products or colours/sizes that were deleted: they can never be sent. */
    @Modifying
    @Query("""
            delete from StockAlert a where a.notifiedAt is null
              and (not exists (select p.id from Product p where p.id = a.productId)
                   or (a.variantId is not null and not exists (select v.id from ProductVariant v where v.id = a.variantId)))
            """)
    int deleteOrphans();

    /** Emails are kept only as long as needed: sent alerts after a while, and waits that never ended. */
    @Modifying
    @Query("""
            delete from StockAlert a
            where (a.notifiedAt is not null and a.notifiedAt < :notifiedBefore)
               or (a.notifiedAt is null and a.createdAt < :createdBefore)
            """)
    int deleteOld(@Param("notifiedBefore") Instant notifiedBefore, @Param("createdBefore") Instant createdBefore);
}
