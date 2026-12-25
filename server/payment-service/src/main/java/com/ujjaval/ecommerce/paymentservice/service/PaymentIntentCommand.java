package com.ujjaval.ecommerce.paymentservice.service;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class PaymentIntentCommand {
    private final long orderId;
    private final long amountCents;
    private final String currency;
    private final String receiptEmail;
    private final String shippingName;
    private final String shippingPhone;
    private final String line1;
    private final String line2;
    private final String city;
    private final String state;
    private final String postalCode;
}
