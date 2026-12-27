package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.OrderRefund;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;

import java.util.List;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

final class OrderViews {

    private OrderViews() {
    }

    static OrderView view(CustomerOrder o, List<OrderRefund> refunds) {
        List<ItemView> items = o.getItems().stream()
                .map(i -> new ItemView(i.getProductId(), i.getProductName(), i.getBrand(), i.getImageUrl(),
                        fromCents(i.getUnitPriceCents()), i.getQuantity(), fromCents(i.getLineTotalCents()),
                        i.getVariantId(), i.getColor(), i.getSize()))
                .toList();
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
                OrderCancellation.customerMayCancel(o));
    }

    static OrderRow row(CustomerOrder o) {
        return new OrderRow(o.getId(), (o.getFirstName() + " " + o.getLastName()).trim(), o.getCustomerEmail(),
                o.getPaymentStatus().name(), o.getPaymentMethod().name(), o.getFulfillmentStatus().name(),
                o.getItems().stream().mapToInt(i -> i.getQuantity()).sum(), fromCents(o.getTotalCents()),
                fromCents(o.getRefundedCents()), o.getCreatedAt());
    }
}
