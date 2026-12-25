package com.ujjaval.ecommerce.paymentservice.dto;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Getter
@Builder
public class OrderResponse {

    private final Long orderId;
    private final String status;
    private final boolean paymentFailed;
    private final String failureReason;

    private final String email;
    private final ShippingAddress shippingAddress;
    private final String shippingOption;
    private final String deliveryType;

    private final List<Item> items;
    private final BigDecimal subtotal;
    private final BigDecimal deliveryCharge;
    private final BigDecimal total;
    private final String currency;

    private final String chargeId;
    private final String receiptUrl;
    private final Card card;

    private final Instant createdAt;
    private final Instant paidAt;

    @Getter
    @Builder
    public static class Item {
        private final int productId;
        private final String productName;
        private final String brand;
        private final String imageURL;
        private final BigDecimal unitPrice;
        private final int quantity;
        private final BigDecimal lineTotal;
    }

    @Getter
    @Builder
    public static class Card {
        private final String brand;
        private final String last4;
        private final Long expMonth;
        private final Long expYear;
    }
}
