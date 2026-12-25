package com.ujjaval.ecommerce.paymentservice.service;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class WebhookEvent {
    private final String type;
    /** Id of the PaymentIntent the event is about, or null for other object types. */
    private final String paymentIntentId;
}
