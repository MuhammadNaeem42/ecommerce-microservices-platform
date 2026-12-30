package com.dosh.ecommerce.financeservice.repository;

import com.dosh.ecommerce.financeservice.entity.SellerPackage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface SellerPackageRepository extends JpaRepository<SellerPackage, Long> {

    List<SellerPackage> findBySubOrderIdIn(Collection<Long> ids);

    /** When the next delivered package of the shop settles (null if none is waiting). */
    @Query("""
            select min(p.settlesAt) from SellerPackage p
            where p.sellerId = :seller and p.held = false and p.settlesAt > :now""")
    Instant nextSettlement(@Param("seller") Long sellerId, @Param("now") Instant now);

    /** Packages kept back by a return that is still open. */
    long countBySellerIdAndHeldTrue(Long sellerId);
}
