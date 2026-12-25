package com.ujjaval.ecommerce.paymentservice.service;

/** Talks to the card processor. Implemented by {@link StripePaymentGateway}. */
public interface PaymentGateway {

    boolean isConfigured();

    boolean isWebhookConfigured();

    PaymentIntentDetails createPaymentIntent(PaymentIntentCommand command);

    PaymentIntentDetails retrievePaymentIntent(String paymentIntentId);

    /** Verifies the Stripe-Signature header and parses the event. Throws ApiException(400) when invalid. */
    WebhookEvent parseWebhookEvent(String payload, String signatureHeader);
}
