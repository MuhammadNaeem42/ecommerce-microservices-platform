package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.OrderRefund;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway;
import com.dosh.ecommerce.paymentservice.gateway.PaymentGateway.RefundDetails;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.dosh.ecommerce.paymentservice.repository.OrderRefundRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Refunds through Stripe. The refund row is saved before Stripe is called and its id is the idempotency
 * key, so a retried request can never refund twice. Cash on delivery orders cannot go back through Stripe:
 * the store pays those back itself (cash or bank transfer) and the refund here only records it.
 */
@Service
public class RefundService {

    private final CustomerOrderRepository orders;
    private final OrderRefundRepository refunds;
    private final PaymentGateway gateway;
    private final TransactionTemplate tx;

    public RefundService(CustomerOrderRepository orders, OrderRefundRepository refunds, PaymentGateway gateway,
                         TransactionTemplate tx) {
        this.orders = orders;
        this.refunds = refunds;
        this.gateway = gateway;
        this.tx = tx;
    }

    /** Refunds amountCents (null = everything not refunded yet) and returns the amount refunded. */
    public long refund(Long orderId, Long amountCents, String reason, String actor) {
        return refund(orderId, amountCents, reason, actor, null);
    }

    /** returnId: the customer return this pays for, recorded on the refund. */
    public long refund(Long orderId, Long amountCents, String reason, String actor, Long returnId) {
        OrderRefund pending = tx.execute(status -> {
            CustomerOrder order = orders.findById(orderId)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found."));
            if (!order.getPaymentStatus().isPaid() || (order.getPaymentIntentId() == null && !order.isCashOnDelivery())) {
                throw new ApiException(HttpStatus.CONFLICT, "Only paid orders can be refunded.");
            }
            long refundable = order.refundableCents();
            long amount = amountCents == null ? refundable : amountCents;
            if (refundable <= 0) {
                throw new ApiException(HttpStatus.CONFLICT, "This order has already been refunded in full.");
            }
            if (amount <= 0 || amount > refundable) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "You can refund at most " + Money.fromCents(refundable) + " " + order.getCurrency().toUpperCase() + ".");
            }
            OrderRefund refund = new OrderRefund(order, amount, blankToNull(reason), actor);
            refund.setReturnId(returnId);
            return refunds.save(refund);
        });

        if (orders.findById(orderId).orElseThrow().isCashOnDelivery()) {
            tx.executeWithoutResult(status -> {
                OrderRefund refund = refunds.findById(pending.getId()).orElseThrow();
                CustomerOrder order = orders.findById(orderId).orElseThrow();
                refund.setStatus(OrderRefund.Status.SUCCEEDED);
                order.setRefundedCents(Math.min(order.getTotalCents(), order.getRefundedCents() + refund.getAmountCents()));
                PaymentSync.updateRefundStatus(order);
            });
            return pending.getAmountCents();
        }

        RefundDetails result;
        try {
            result = gateway.createRefund(orders.findById(orderId).orElseThrow().getPaymentIntentId(),
                    pending.getAmountCents(), "refund-" + pending.getId(), reason);
        } catch (ApiException e) {
            tx.executeWithoutResult(status -> refunds.findById(pending.getId()).ifPresent(r -> {
                r.setStatus(OrderRefund.Status.FAILED);
                r.setFailureMessage(PaymentSync.truncate(e.getMessage()));
            }));
            throw e;
        }

        tx.executeWithoutResult(status -> {
            OrderRefund refund = refunds.findById(pending.getId()).orElseThrow();
            CustomerOrder order = orders.findById(orderId).orElseThrow();
            refund.setStripeRefundId(result.id());
            if ("failed".equals(result.status()) || "canceled".equals(result.status())) {
                refund.setStatus(OrderRefund.Status.FAILED);
                refund.setFailureMessage(result.failureReason());
                return;
            }
            refund.setStatus("succeeded".equals(result.status()) ? OrderRefund.Status.SUCCEEDED : OrderRefund.Status.PENDING);
            order.setRefundedCents(Math.min(order.getTotalCents(), order.getRefundedCents() + refund.getAmountCents()));
            PaymentSync.updateRefundStatus(order);
        });
        OrderRefund saved = refunds.findById(pending.getId()).orElseThrow();
        if (saved.getStatus() == OrderRefund.Status.FAILED) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Stripe could not complete the refund"
                    + (saved.getFailureMessage() != null ? ": " + saved.getFailureMessage() : "."));
        }
        return saved.getAmountCents();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
