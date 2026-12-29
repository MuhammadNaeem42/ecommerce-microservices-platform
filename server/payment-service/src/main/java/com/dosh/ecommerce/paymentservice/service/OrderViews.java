package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.OrderRefund;
import com.dosh.ecommerce.paymentservice.entity.OrderItem;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrder;

import java.util.List;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

final class OrderViews {

    private OrderViews() {
    }

    static ItemView item(OrderItem i) {
        return new ItemView(i.getProductId(), i.getProductName(), i.getBrand(), i.getImageUrl(),
                fromCents(i.getUnitPriceCents()), i.getQuantity(), fromCents(i.getLineTotalCents()),
                i.getVariantId(), i.getColor(), i.getSize());
    }

    static SellerRef seller(SubOrder s) {
        return s.getSellerId() == null ? null : new SellerRef(s.getSellerId(), s.getSellerName(), s.getSellerSlug());
    }

    static PackageView pkg(SubOrder s) {
        return new PackageView(s.getId(), s.getNumber(), seller(s), s.getStatus().name(),
                s.getItems().stream().map(OrderViews::item).toList(), fromCents(s.getSubtotalCents()),
                fromCents(s.getDiscountCents()), s.getCarrier(), s.getTrackingNumber(), s.getRejectReason(),
                s.getRefundCents() == null ? null : fromCents(s.getRefundCents()), s.getAcceptedAt(), s.getPackedAt(),
                s.getShippedAt(), s.getDeliveredAt(), s.getClosedAt());
    }

    static OrderView view(CustomerOrder o, List<OrderRefund> refunds) {
        List<ItemView> items = o.getItems().stream().map(OrderViews::item).toList();
        CardView card = o.getCardLast4() == null ? null
                : new CardView(o.getCardBrand(), o.getCardLast4(), o.getCardExpMonth(), o.getCardExpYear());
        return new OrderView(o.getId(), o.getPaymentStatus().name(), o.getPaymentMethod().name(),
                o.getFulfillmentStatus().name(), o.getStockStatus().name(),
                o.getPaymentStatus() == PaymentStatus.PAYMENT_FAILED, o.getFailureReason(),
                o.getUsername(), o.getCustomerEmail(),
                new ShippingAddress(o.getFirstName(), o.getLastName(), o.getCustomerEmail(), o.getAddressLine1(),
                        o.getAddressLine2(), o.getCity(), o.getStateCode(), o.getZipCode(), o.getPhoneNumber()),
                o.getShippingOption(), o.getDeliveryType(), items, fromCents(o.getSubtotalCents()),
                o.getDiscountCode(), fromCents(o.getDiscountCents()), fromCents(o.getDeliveryChargeCents()), fromCents(o.getPaymentFeeCents()), fromCents(o.getTotalCents()),
                fromCents(o.getRefundedCents()),
                o.getCurrency(), o.getReceiptUrl(), card, o.getCarrier(), o.getTrackingNumber(), o.getCancelReason(),
                refunds.stream().map(r -> new RefundView(r.getId(), fromCents(r.getAmountCents()), r.getReason(),
                        r.getStatus().name(), r.getFailureMessage(), r.getCreatedBy(), r.getCreatedAt())).toList(),
                o.getCreatedAt(), o.getPaidAt(), o.getShippedAt(), o.getDeliveredAt(), o.getCancelledAt(),
                OrderCancellation.customerMayCancel(o), o.getSubOrders().stream().map(OrderViews::pkg).toList());
    }

    static OrderRow row(CustomerOrder o) {
        return new OrderRow(o.getId(), (o.getFirstName() + " " + o.getLastName()).trim(), o.getCustomerEmail(),
                o.getPaymentStatus().name(), o.getPaymentMethod().name(), o.getFulfillmentStatus().name(),
                o.getItems().stream().mapToInt(i -> i.getQuantity()).sum(), fromCents(o.getTotalCents()),
                fromCents(o.getRefundedCents()), o.getCreatedAt(),
                o.getSubOrders().stream().map(SubOrder::getSellerName).filter(java.util.Objects::nonNull).toList());
    }

    /**
     * What the courier collects for a package of a cash on delivery order still unpaid: its items less their share of
     * the discount, plus a share of the delivery charge and cash fee in proportion. The packages add up to the order's
     * total. Zero for card orders and paid ones.
     */
    static long cashDueCents(CustomerOrder o, SubOrder sub) {
        if (o.getPaymentStatus() != PaymentStatus.CASH_DUE || !sub.isLive()) {
            return 0;
        }
        List<SubOrder> live = o.liveSubOrders();
        long[] nets = live.stream().mapToLong(SubOrder::netCents).toArray();
        long extras = o.getTotalCents() - java.util.Arrays.stream(nets).sum();
        long[] shares = Money.split(extras, nets);
        return sub.netCents() + shares[live.indexOf(sub)];
    }
}
