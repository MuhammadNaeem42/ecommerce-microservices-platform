package com.dosh.ecommerce.paymentservice.service;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.TrackOrderRequest;
import com.dosh.ecommerce.paymentservice.dto.OrderDtos.TrackedItem;
import com.dosh.ecommerce.paymentservice.dto.OrderDtos.TrackedOrder;
import com.dosh.ecommerce.paymentservice.dto.OrderDtos.TrackedPackage;
import com.dosh.ecommerce.paymentservice.entity.CustomerOrder;
import com.dosh.ecommerce.paymentservice.entity.OrderItem;
import com.dosh.ecommerce.paymentservice.exception.ApiException;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

import static com.dosh.ecommerce.paymentservice.service.Money.fromCents;

/**
 * Lets anyone follow an order with its number and the email it was placed with, so guests (who have no My
 * orders) can see where it is. A wrong number and a wrong email get the same answer, so the form cannot be used
 * to find out which orders exist; nginx limits how often an address can try.
 */
@Service
public class OrderTracking {

    static final String NOT_FOUND = "We couldn't find an order with that number and email. Check both and try again.";

    private final CustomerOrderRepository orders;

    public OrderTracking(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public TrackedOrder track(TrackOrderRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        CustomerOrder o = orders.findById(request.orderNumber())
                .filter(order -> order.getCustomerEmail() != null
                        && order.getCustomerEmail().trim().toLowerCase(Locale.ROOT).equals(email))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, NOT_FOUND));
        return new TrackedOrder(o.getId(), o.getPaymentStatus().name(), o.getPaymentMethod().name(),
                o.getFulfillmentStatus().name(),
                o.getItems().stream().map(OrderTracking::item).toList(),
                fromCents(o.getTotalCents()), fromCents(o.getRefundedCents()), o.getCurrency(), o.getDeliveryType(),
                o.getCity(), o.getStateCode(), o.getCarrier(), o.getTrackingNumber(), o.getCancelReason(),
                o.getCreatedAt(), o.getPaidAt(), o.getShippedAt(), o.getDeliveredAt(), o.getCancelledAt(),
                o.getUsername() != null,
                o.getSubOrders().stream().map(s -> new TrackedPackage(s.getNumber(), OrderViews.seller(s),
                        s.getStatus().name(), s.getItems().stream().map(OrderTracking::item).toList(), s.getCarrier(),
                        s.getTrackingNumber(), s.getRejectReason(), s.getShippedAt(), s.getDeliveredAt())).toList());
    }

    private static TrackedItem item(OrderItem i) {
        return new TrackedItem(i.getProductName(), i.getBrand(), i.getImageUrl(), i.getVariantLabel(), i.getQuantity());
    }
}
