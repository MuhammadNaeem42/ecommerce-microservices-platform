package com.ujjaval.ecommerce.paymentservice.service;

import lombok.Builder;
import lombok.Getter;

/** The parts of a Stripe PaymentIntent (and its latest charge) that the order flow relies on. */
@Getter
@Builder
public class PaymentIntentDetails {
    private final String id;
    private final String clientSecret;
    private final String status;
    private final Long amount;
    private final String currency;
    /** Value of the order_id metadata set when the intent was created. */
    private final String orderIdMetadata;
    private final String lastErrorMessage;

    private final String chargeId;
    private final String balanceTransactionId;
    private final String receiptUrl;
    private final String cardBrand;
    private final String cardLast4;
    private final Long cardExpMonth;
    private final Long cardExpYear;
}
