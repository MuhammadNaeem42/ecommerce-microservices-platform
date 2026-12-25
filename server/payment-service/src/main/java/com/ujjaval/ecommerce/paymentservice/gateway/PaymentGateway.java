package com.ujjaval.ecommerce.paymentservice.gateway;

/** The card processor, behind an interface so tests can run without Stripe. */
public interface PaymentGateway {

    boolean isConfigured();

    boolean isWebhookConfigured();

    /** The browser-side key (pk_...), or null. */
    String publishableKey();

    PaymentIntentDetails createPaymentIntent(PaymentIntentCommand command);

    PaymentIntentDetails retrievePaymentIntent(String paymentIntentId);

    RefundDetails createRefund(String paymentIntentId, long amountCents, String idempotencyKey, String reason);

    /** Verifies the Stripe-Signature header and extracts the event. */
    WebhookEvent parseWebhookEvent(String payload, String signatureHeader);

    record PaymentIntentCommand(long orderId, long amountCents, String currency, String receiptEmail,
                                String shippingName, String shippingPhone, String line1, String line2,
                                String city, String state, String postalCode) {
    }

    record PaymentIntentDetails(String id, String clientSecret, String status, Long amount, String currency,
                                String orderIdMetadata, String lastErrorMessage, String chargeId,
                                String balanceTransactionId, String receiptUrl, String cardBrand, String cardLast4,
                                Long cardExpMonth, Long cardExpYear, long amountRefunded) {
    }

    record RefundDetails(String id, String status, String failureReason) {
    }

    /** type is the Stripe event type; paymentIntentId is set for payment, charge and refund events. */
    record WebhookEvent(String type, String paymentIntentId) {
    }
}
