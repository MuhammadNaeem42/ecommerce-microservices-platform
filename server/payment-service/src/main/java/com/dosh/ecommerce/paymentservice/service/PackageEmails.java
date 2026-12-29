package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.client.NotificationClient.*;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrder;
import com.dosh.ecommerce.paymentservice.entity.SubOrderStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

/**
 * Emails about one package. Customers hear about each package of an order sent in several (shipped, or rejected);
 * an order in one package keeps the order's own emails. Sellers hear about their new orders, and about the ones the
 * customer or the store cancelled.
 */
final class PackageEmails {

    static final String SHIPPED = "SHIPPED";
    static final String REJECTED = "REJECTED";
    static final String NEW_ORDER = "NEW_ORDER";
    static final String CANCELLED = "CANCELLED";

    private PackageEmails() {
    }

    /** The customer's emails this package calls for, once the order's confirmation went out. */
    static List<String> customerWanted(CustomerOrder o, SubOrder s, Set<String> sent) {
        if (!o.isSplit() || o.getFulfillmentStatus() == FulfillmentStatus.CANCELLED) {
            return List.of(); // a cancelled order's own email says it all
        }
        List<String> wanted = new ArrayList<>();
        // sent, even if it arrived before this email could go out; once the whole order has arrived, its own email says so
        boolean sentOff = s.getStatus().isSent() && o.getFulfillmentStatus() != FulfillmentStatus.DELIVERED;
        if (sentOff || sent.contains(SHIPPED)) {
            wanted.add(SHIPPED);
        }
        if (s.getStatus() == SubOrderStatus.REJECTED) {
            wanted.add(REJECTED);
        }
        return wanted;
    }

    /**
     * The seller's emails: the new order once it is placed (unless it was stopped before they heard of it), and a
     * cancellation if it stopped after. A package the seller rejected themselves is left out by OrderEvents.
     */
    static List<String> sellerWanted(CustomerOrder o, SubOrder s, Set<String> sent) {
        if (s.getSellerId() == null || !OrderEmails.PLACED_STATUSES.contains(o.getPaymentStatus())) {
            return List.of();
        }
        List<String> wanted = new ArrayList<>();
        if (s.isLive() || sent.contains(NEW_ORDER)) {
            wanted.add(NEW_ORDER);
            if (!s.isLive()) {
                wanted.add(CANCELLED);
            }
        }
        return wanted;
    }

    static OrderEmail customerEmail(CustomerOrder o, SubOrder s, String event) {
        OrderEmail order = OrderEmails.email(o, OrderEmails.PLACED, 0);
        List<Item> items = s.getItems().stream().map(i -> OrderEmails.item(o, i)).toList();
        PackageDetails pkg = new PackageDetails(s.getNumber(), o.getSubOrders().size(), s.getSellerName(), items,
                s.getCarrier(), s.getTrackingNumber(), s.getRejectReason(),
                s.getRefundCents() == null ? null : fromCents(s.getRefundCents()),
                fromCents(OrderViews.cashDueCents(o, s)));
        OrderDetails d = order.order();
        OrderDetails details = new OrderDetails(d.orderId(), d.firstName(), d.lastName(), d.signedIn(), d.paymentMethod(),
                d.items(), d.subtotal(), d.discountCode(), d.discount(), d.deliveryType(), d.deliveryCharge(),
                d.paymentFee(), d.total(), d.refunded(), d.currency(), d.address(), s.getCarrier(), s.getTrackingNumber(),
                d.cancelReason(), null, pkg);
        String kind = SHIPPED.equals(event) ? "PACKAGE_SHIPPED" : "PACKAGE_REJECTED";
        return new OrderEmail(o.stockReference() + ":" + kind + ":" + s.getNumber(), o.getCustomerEmail(), kind, details);
    }

    static SellerOrderEmail sellerEmail(CustomerOrder o, SubOrder s, String event, String to, String shopName) {
        List<Item> items = s.getItems().stream().map(i -> OrderEmails.item(o, i)).toList();
        String note = !CANCELLED.equals(event) ? null
                : s.getStatus() == SubOrderStatus.REJECTED ? s.getRejectReason() : o.getCancelReason();
        return new SellerOrderEmail("suborder-" + s.getId() + ":" + event, to, event, shopName, o.getId(), s.getId(),
                s.reference(), items, fromCents(s.netCents()), o.getCurrency(), o.getPaymentMethod().name(),
                o.isCashOnDelivery() ? fromCents(OrderViews.cashDueCents(o, s)) : null, o.getDeliveryType(), o.getCity(),
                note);
    }
}
