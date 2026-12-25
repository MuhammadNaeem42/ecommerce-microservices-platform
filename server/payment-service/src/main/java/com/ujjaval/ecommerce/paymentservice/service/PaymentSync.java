package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway.PaymentIntentDetails;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** Applies what Stripe reports about a PaymentIntent to an order. Stripe is the source of truth. */
@Component
public class PaymentSync {

    private static final Logger log = LoggerFactory.getLogger(PaymentSync.class);

    public void apply(CustomerOrder order, PaymentIntentDetails intent) {
        if (!intent.id().equals(order.getPaymentIntentId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Payment does not belong to this order.");
        }
        String status = intent.status();
        if ("succeeded".equals(status)) {
            if (!order.getPaymentStatus().isPaid()) {
                boolean amountMatches = intent.amount() != null && intent.amount() == order.getTotalCents()
                        && order.getCurrency().equalsIgnoreCase(intent.currency());
                boolean orderMatches = intent.orderIdMetadata() == null
                        || intent.orderIdMetadata().equals(String.valueOf(order.getId()));
                if (!amountMatches || !orderMatches) {
                    log.error("PaymentIntent {} does not match order {} ({} {} vs {} {})", intent.id(), order.getId(),
                            intent.amount(), intent.currency(), order.getTotalCents(), order.getCurrency());
                    order.setPaymentStatus(PaymentStatus.PAYMENT_FAILED);
                    order.setFailureReason("The paid amount does not match the order total. Please contact us.");
                    return;
                }
                order.setPaymentStatus(PaymentStatus.PAID);
                order.setPaidAt(Instant.now());
                order.setFailureReason(null);
                log.info("Order {} paid ({} cents)", order.getId(), order.getTotalCents());
            }
            if (intent.chargeId() != null) {
                order.setChargeId(intent.chargeId());
                order.setBalanceTransactionId(intent.balanceTransactionId());
                order.setReceiptUrl(intent.receiptUrl());
                if (intent.cardLast4() != null) {
                    order.setCardBrand(intent.cardBrand());
                    order.setCardLast4(intent.cardLast4());
                    order.setCardExpMonth(intent.cardExpMonth());
                    order.setCardExpYear(intent.cardExpYear());
                }
            }
            if (intent.amountRefunded() != order.getRefundedCents()) {
                // Also covers refunds made directly in the Stripe dashboard.
                order.setRefundedCents(intent.amountRefunded());
            }
            updateRefundStatus(order);
        } else if (!order.getPaymentStatus().isPaid() && ("canceled".equals(status)
                || ("requires_payment_method".equals(status) && intent.lastErrorMessage() != null))) {
            // A declined card leaves the intent in requires_payment_method with an error. The customer may
            // retry with another card, which can still move this order to PAID later.
            order.setPaymentStatus(PaymentStatus.PAYMENT_FAILED);
            order.setFailureReason(truncate(intent.lastErrorMessage() != null
                    ? intent.lastErrorMessage() : "The payment was cancelled."));
        }
        // processing / requires_action / requires_confirmation: still in flight.
    }

    public static void updateRefundStatus(CustomerOrder order) {
        if (!order.getPaymentStatus().isPaid()) {
            return;
        }
        if (order.getRefundedCents() <= 0) {
            order.setPaymentStatus(PaymentStatus.PAID);
        } else if (order.getRefundedCents() >= order.getTotalCents()) {
            order.setPaymentStatus(PaymentStatus.REFUNDED);
        } else {
            order.setPaymentStatus(PaymentStatus.PARTIALLY_REFUNDED);
        }
    }

    static String truncate(String s) {
        return s == null || s.length() <= 500 ? s : s.substring(0, 500);
    }
}
