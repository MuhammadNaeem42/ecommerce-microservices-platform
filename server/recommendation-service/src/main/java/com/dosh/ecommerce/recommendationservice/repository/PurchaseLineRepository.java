package com.dosh.ecommerce.recommendationservice.repository;

import com.dosh.ecommerce.recommendationservice.entity.PurchaseLine;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface PurchaseLineRepository extends JpaRepository<PurchaseLine, Long> {

    @Modifying
    @Query("delete from PurchaseLine l where l.orderRef = :orderRef")
    int deleteByOrderRef(@Param("orderRef") String orderRef);

    long countByOrderRef(String orderRef);

    /** Products found in the same orders as any of the given ones: most shared orders first, then most recent. */
    @Query("""
            select b.productId from PurchaseLine a, PurchaseLine b
            where a.orderRef = b.orderRef and a.productId in :ids and b.productId not in :ids
            group by b.productId
            order by count(distinct b.orderRef) desc, max(b.placedAt) desc, b.productId desc
            """)
    List<Long> boughtTogether(@Param("ids") Collection<Long> productIds, Pageable page);

    @Query("select count(distinct l.orderRef) from PurchaseLine l")
    long countOrders();
}
