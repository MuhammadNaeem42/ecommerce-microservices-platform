package com.ujjaval.ecommerce.paymentservice.repository;

import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.StockStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long>, JpaSpecificationExecutor<CustomerOrder> {

    Optional<CustomerOrder> findByPaymentIntentId(String paymentIntentId);

    List<CustomerOrder> findByUsernameOrderByCreatedAtDesc(String username);

    /** Paid orders whose stock was not taken yet (the catalog was unreachable); retried by a scheduled job. */
    @Query("select o.id from CustomerOrder o where o.paymentStatus = :status and o.stockStatus = :stock and o.paidAt < :before")
    List<Long> findIdsAwaitingStock(@Param("status") PaymentStatus status, @Param("stock") StockStatus stock,
                                    @Param("before") Instant before, Pageable pageable);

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
}
