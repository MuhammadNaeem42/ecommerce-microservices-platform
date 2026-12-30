package com.dosh.ecommerce.paymentservice.repository;

import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrder;
import com.dosh.ecommerce.paymentservice.entity.SubOrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SubOrderRepository extends JpaRepository<SubOrder, Long>, JpaSpecificationExecutor<SubOrder> {

    /** The order a seller's package belongs to, if the package is theirs. */
    @Query("select s.order.id from SubOrder s where s.id = :id and s.sellerId = :seller")
    Optional<Long> findOrderIdForSeller(@Param("id") Long id, @Param("seller") Long sellerId);

    /** Rejected packages whose items have not been put back in stock yet (see StockSyncService). */
    @Query("select s.id from SubOrder s where s.status = :status and s.restocked is null order by s.id")
    List<Long> findIdsToRestock(@Param("status") SubOrderStatus status, Pageable pageable);

    @Modifying
    @Transactional
    @Query("update SubOrder s set s.restocked = :done where s.id = :id and s.restocked is null")
    int markRestocked(@Param("id") Long id, @Param("done") boolean done);

    @Modifying
    @Transactional
    @Query("update SubOrder s set s.customerEmailed = :customer, s.sellerEmailed = :seller where s.id = :id")
    int markEmailed(@Param("id") Long id, @Param("customer") String customer, @Param("seller") String seller);

    @Modifying
    @Transactional
    @Query("update SubOrder s set s.financeState = :state where s.id = :id")
    int markFinanced(@Param("id") Long id, @Param("state") String state);

    /** [status, count] of a seller's packages in placed orders. */
    @Query("""
            select s.status, count(s) from SubOrder s join s.order o
            where s.sellerId = :seller and o.paymentStatus in :placed group by s.status
            """)
    List<Object[]> countByStatus(@Param("seller") Long sellerId, @Param("placed") Collection<PaymentStatus> placed);

    /** One row: [packages, net sales in cents] of a seller's packages placed since then, not rejected or cancelled. */
    @Query("""
            select count(s), coalesce(sum(s.subtotalCents - s.discountCents), 0) from SubOrder s join s.order o
            where s.sellerId = :seller and o.paymentStatus in :placed and s.status not in :closed and o.createdAt >= :since
            """)
    List<Object[]> salesSince(@Param("seller") Long sellerId, @Param("placed") Collection<PaymentStatus> placed,
                              @Param("closed") Collection<SubOrderStatus> closed, @Param("since") Instant since);

    @Query("""
            select coalesce(sum(i.quantity), 0) from OrderItem i join i.subOrder s join s.order o
            where s.sellerId = :seller and o.paymentStatus in :placed and s.status not in :closed and o.createdAt >= :since
            """)
    long unitsSince(@Param("seller") Long sellerId, @Param("placed") Collection<PaymentStatus> placed,
                    @Param("closed") Collection<SubOrderStatus> closed, @Param("since") Instant since);

    /**
     * A seller's customers, one row each: [email, packages, net spent in cents, first order, last order], most recent
     * first. like: a lowercase LIKE pattern on the email or name, or null for everyone.
     */
    @Query(value = """
            select o.customerEmail, count(s), sum(s.subtotalCents - s.discountCents), min(o.createdAt), max(o.createdAt)
            from SubOrder s join s.order o
            where s.sellerId = :seller and o.paymentStatus in :placed and s.status not in :closed
              and (:like is null or lower(o.customerEmail) like :like escape '\\'
                   or lower(concat(concat(o.firstName, ' '), o.lastName)) like :like escape '\\')
            group by o.customerEmail order by max(o.createdAt) desc
            """, countQuery = """
            select count(distinct o.customerEmail) from SubOrder s join s.order o
            where s.sellerId = :seller and o.paymentStatus in :placed and s.status not in :closed
              and (:like is null or lower(o.customerEmail) like :like escape '\\'
                   or lower(concat(concat(o.firstName, ' '), o.lastName)) like :like escape '\\')
            """)
    Page<Object[]> customers(@Param("seller") Long sellerId, @Param("placed") Collection<PaymentStatus> placed,
                             @Param("closed") Collection<SubOrderStatus> closed, @Param("like") String like,
                             Pageable pageable);

    /** These customers' orders from this seller, newest first (their latest name and town). */
    @Query("""
            select o from SubOrder s join s.order o
            where s.sellerId = :seller and o.customerEmail in :emails and o.paymentStatus in :placed
            order by o.createdAt desc
            """)
    List<CustomerOrder> ordersOf(@Param("seller") Long sellerId, @Param("emails") Collection<String> emails,
                                 @Param("placed") Collection<PaymentStatus> placed);

    /** [email, units] these customers bought from this seller. */
    @Query("""
            select o.customerEmail, sum(i.quantity) from OrderItem i join i.subOrder s join s.order o
            where s.sellerId = :seller and o.customerEmail in :emails and o.paymentStatus in :placed
              and s.status not in :closed
            group by o.customerEmail
            """)
    List<Object[]> unitsOf(@Param("seller") Long sellerId, @Param("emails") Collection<String> emails,
                           @Param("placed") Collection<PaymentStatus> placed,
                           @Param("closed") Collection<SubOrderStatus> closed);

    @Query("""
            select count(distinct o.customerEmail) from SubOrder s join s.order o
            where s.sellerId = :seller and o.paymentStatus in :placed and s.status not in :closed
            """)
    long countCustomers(@Param("seller") Long sellerId, @Param("placed") Collection<PaymentStatus> placed,
                        @Param("closed") Collection<SubOrderStatus> closed);
}
