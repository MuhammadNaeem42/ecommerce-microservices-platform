package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.NotificationClient.*;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.OrderItem;
import com.dosh.ecommerce.paymentservice.entity.SubOrder;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

/** Which emails an order calls for, and what they say. */
final class OrderEmails {

    static final String PLACED = "PLACED";
    static final String SHIPPED = "SHIPPED";
    static final String CANCELLED = "CANCELLED";
    static final String DELIVERED = "DELIVERED";

    /** Orders the customer really placed: cash orders, and card orders that were paid (even if refunded since). */
    static final Set<PaymentStatus> PLACED_STATUSES = EnumSet.of(PaymentStatus.CASH_DUE, PaymentStatus.PAID,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    private OrderEmails() {
    }

    /**
     * The emails this order should have had by now, in order. A checkout that was never paid gets none; a cancelled
     * order gets only the cancellation if it was cancelled before its confirmation went out.
     */
    static List<String> wanted(CustomerOrder order, Set<String> alreadySent) {
        if (!PLACED_STATUSES.contains(order.getPaymentStatus())) {
            return List.of();
        }
        if (order.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
            return List.of(CANCELLED);
        }
        List<String> wanted = new ArrayList<>(List.of(PLACED));
        // a shipping email only while it is on its way: an order delivered straight away needs none. An order sent in
        // several packages gets one per package instead (PackageEmails).
        if (!order.isSplit() && (order.getFulfillmentStatus() == FulfillmentStatus.SHIPPED || alreadySent.contains(SHIPPED))) {
            wanted.add(SHIPPED);
        }
        if (order.wantsDeliveredEmail()
                && (order.getFulfillmentStatus() == FulfillmentStatus.DELIVERED || alreadySent.contains(DELIVERED))) {
            wanted.add(DELIVERED);
        }
        return wanted;
    }

    static Set<String> parse(String emailed) {
        Set<String> sent = new LinkedHashSet<>();
        if (emailed != null) {
            Arrays.stream(emailed.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(sent::add);
        }
        return sent;
    }

    /**
     * returnWindowDays: how long after delivery items can be returned. The delivered email says until when, for orders
     * with an account (returns are asked for in My orders) that are paid for (cash orders open once the cash is in).
     */
    static OrderEmail email(CustomerOrder o, String event, int returnWindowDays) {
        Instant returnBy = DELIVERED.equals(event) && o.getUsername() != null && o.getDeliveredAt() != null
                && returnWindowDays > 0 && o.getPaymentStatus().isPaid() && o.refundableCents() > 0
                ? o.getDeliveredAt().plus(Duration.ofDays(returnWindowDays)) : null;
        List<Item> items = o.getItems().stream().map(i -> item(o, i)).toList();
        OrderDetails details = new OrderDetails(o.getId(), o.getFirstName(), o.getLastName(), o.getUsername() != null,
                o.getPaymentMethod().name(), items, fromCents(o.getSubtotalCents()), o.getDiscountCode(),
                fromCents(o.getDiscountCents()), o.getDeliveryType(), fromCents(o.getDeliveryChargeCents()),
                fromCents(o.getPaymentFeeCents()), fromCents(o.getTotalCents()), fromCents(o.getRefundedCents()),
                o.getCurrency(), new Address(o.getAddressLine1(), o.getAddressLine2(), o.getCity(), o.getStateCode(),
                o.getZipCode()), o.getCarrier(), o.getTrackingNumber(), o.getCancelReason(), returnBy, null);
        return new OrderEmail(o.stockReference() + ":" + event, o.getCustomerEmail(), event, details);
    }

    /** soldBy: the shop sending it, so the confirmation shows who sends what. */
    static Item item(CustomerOrder o, OrderItem i) {
        return new Item(i.getProductName(), i.getBrand(), i.getVariantLabel(), i.getQuantity(),
                fromCents(i.getUnitPriceCents()), fromCents(i.getLineTotalCents()),
                o.packageOf(i).map(SubOrder::getSellerName).orElse(null));
    }
}
