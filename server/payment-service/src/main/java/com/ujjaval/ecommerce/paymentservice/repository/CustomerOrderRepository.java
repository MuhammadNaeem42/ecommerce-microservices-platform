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

    /**
     * Products that appear in the same orders as the given ones, most shared orders first. Counts placed
     * orders only: abandoned checkouts, cancelled orders and full refunds say nothing about what goes together.
     */
    @Query("""
            select j.productId from OrderItem i join i.order o join o.items j
            where i.productId in :ids and j.productId not in :ids
              and o.paymentStatus in :placed and o.fulfillmentStatus <> :cancelled
            group by j.productId order by count(distinct o.id) desc, max(o.createdAt) desc
            """)
    List<Long> boughtTogether(@Param("ids") Collection<Long> productIds,
                              @Param("placed") Collection<PaymentStatus> placed,
                              @Param("cancelled") FulfillmentStatus cancelled, Pageable pageable);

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

    /** Whether the customer has a delivered, non-cancelled order containing the product. */
    @Query("""
            select count(o) > 0 from CustomerOrder o join o.items i
            where o.username = :username and i.productId = :productId
              and o.fulfillmentStatus = com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus.DELIVERED
              and o.paymentStatus in :statuses
            """)
    boolean hasReceived(@Param("username") String username, @Param("productId") Long productId,
                        @Param("statuses") Collection<PaymentStatus> statuses);

    /**
     * Orders that used a discount code: placed and not cancelled, plus card checkouts still being paid that
     * started after pendingSince (so the last use of a limited code is held while someone pays). With an email
     * or username, only that customer's orders count.
     */
    @Query("""
            select count(o) from CustomerOrder o
            where o.discountCode = :code
              and o.fulfillmentStatus <> com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus.CANCELLED
              and (o.paymentStatus in :placed
                   or (o.paymentStatus = com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus.PENDING_PAYMENT
                       and o.createdAt >= :pendingSince))
              and ((:email is null and :username is null) or o.customerEmail = :email or o.username = :username)
            """)
    long countDiscountUses(@Param("code") String code, @Param("placed") Collection<PaymentStatus> placed,
                           @Param("pendingSince") Instant pendingSince, @Param("email") String email,
                           @Param("username") String username);

    /** [code, uses] for the admin list (same rule as countDiscountUses, without the email filter). */
    @Query("""
            select o.discountCode, count(o) from CustomerOrder o
            where o.discountCode in :codes
              and o.fulfillmentStatus <> com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus.CANCELLED
              and (o.paymentStatus in :placed
                   or (o.paymentStatus = com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus.PENDING_PAYMENT
                       and o.createdAt >= :pendingSince))
            group by o.discountCode
            """)
    List<Object[]> discountUses(@Param("codes") Collection<String> codes, @Param("placed") Collection<PaymentStatus> placed,
                                @Param("pendingSince") Instant pendingSince);
}
