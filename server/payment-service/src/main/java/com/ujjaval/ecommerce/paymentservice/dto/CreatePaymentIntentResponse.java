package com.ujjaval.ecommerce.paymentservice.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@AllArgsConstructor
public class CreatePaymentIntentResponse {
    private final Long orderId;
    private final String paymentIntentId;
    private final String clientSecret;
    private final String currency;
    private final BigDecimal subtotal;
    private final BigDecimal deliveryCharge;
    private final BigDecimal total;
}
