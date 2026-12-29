package com.dosh.ecommerce.paymentservice.repository;

import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.entity.StockStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long>, JpaSpecificationExecutor<CustomerOrder> {

    Optional<CustomerOrder> findByPaymentIntentId(String paymentIntentId);

    List<CustomerOrder> findByUsernameOrderByCreatedAtDesc(String username);

    /**
     * Paid card orders and placed cash orders whose stock was not taken yet (the catalog was unreachable);
     * retried by a scheduled job.
     */
    @Query("""
            select o.id from CustomerOrder o
            where o.paymentStatus in :statuses and o.stockStatus = :stock and coalesce(o.paidAt, o.createdAt) < :before
            """)
    List<Long> findIdsAwaitingStock(@Param("statuses") Collection<PaymentStatus> statuses,
                                    @Param("stock") StockStatus stock, @Param("before") Instant before,
                                    Pageable pageable);

    long countByUsernameAndPaymentStatusAndFulfillmentStatusIn(String username, PaymentStatus status,
                                                              Collection<FulfillmentStatus> fulfillment);

    /** One row: [count, totalCents] of cash on delivery orders still waiting for their cash. */
    @Query("""
            select count(o), coalesce(sum(o.totalCents), 0) from CustomerOrder o
            where o.paymentStatus = :due and o.fulfillmentStatus <> :cancelled
            """)
    List<Object[]> cashDueTotals(@Param("due") PaymentStatus due, @Param("cancelled") FulfillmentStatus cancelled);

    /** [paidAt, totalCents, refundedCents] of paid orders in the window. */
    @Query("select o.paidAt, o.totalCents, o.refundedCents from CustomerOrder o where o.paidAt >= :since and o.paymentStatus in :paid")
    List<Object[]> paidOrderTotalsSince(@Param("since") Instant since, @Param("paid") Collection<PaymentStatus> paid);

    /** [productId, productName, imageUrl, quantity, revenueCents] of items in paid orders in the window. */
    @Query("""
            select i.productId, max(i.productName), max(i.imageUrl), sum(i.quantity), sum(i.unitPriceCents * i.quantity)
            from OrderItem i join i.order o
            where o.paidAt >= :since and o.paymentStatus in :paid and o.fulfillmentStatus <> :cancelled
            group by i.productId order by sum(i.quantity) desc, sum(i.unitPriceCents * i.quantity) desc
            """)
    List<Object[]> topProductsSince(@Param("since") Instant since, @Param("paid") Collection<PaymentStatus> paid,
                                    @Param("cancelled") FulfillmentStatus cancelled, Pageable pageable);

    long countByPaymentStatusInAndFulfillmentStatusIn(Collection<PaymentStatus> payment,
                                                      Collection<FulfillmentStatus> fulfillment);

    long countByPaymentStatus(PaymentStatus status);

    /** Whether the customer was delivered the product: its package arrived, in an order that wasn't cancelled. */
    @Query("""
            select count(o) > 0 from CustomerOrder o join o.items i join i.subOrder s
            where o.username = :username and i.productId = :productId
              and s.status = com.dosh.ecommerce.paymentservice.entity.SubOrderStatus.DELIVERED
              and o.paymentStatus in :statuses
            """)
    boolean hasReceived(@Param("username") String username, @Param("productId") Long productId,
                        @Param("statuses") Collection<PaymentStatus> statuses);

    /** Orders the other services may not know the latest state of (see OrderEvents), oldest change first. */
    @Query("select o from CustomerOrder o where o.eventsPending is null or o.eventsPending = true order by o.updatedAt, o.id")
    List<CustomerOrder> findWithPendingEvents(Pageable pageable);

    /**
     * Records what OrderEvents told the other services. Only applies if the order is still at the version that
     * was read, and does not count as a change to the order (no version bump, no new pending mark).
     */
    @Modifying(clearAutomatically = true)
    @Transactional
    @Query("""
            update CustomerOrder o set o.eventsPending = :pending, o.publishedRecoState = :reco,
                   o.publishedDiscountState = :discount, o.emailed = :emailed
            where o.id = :id and o.version = :version
            """)
    int markEventsPublished(@Param("id") Long id, @Param("version") long version, @Param("pending") boolean pending,
                            @Param("reco") String reco, @Param("discount") String discount,
                            @Param("emailed") String emailed);

    /** The order row, locked until the transaction ends (one return request at a time per order). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id")
    Optional<CustomerOrder> lockById(@Param("id") Long id);
}
