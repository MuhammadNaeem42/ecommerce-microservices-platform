package com.ujjaval.ecommerce.paymentservice.gateway;

import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.*;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.PaymentIntentRetrieveParams;
import com.stripe.param.RefundCreateParams;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class StripePaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(StripePaymentGateway.class);

    private final String secretKey;
    private final String publishableKey;
    private final String webhookSecret;
    private final String storeName;

    public StripePaymentGateway(@Value("${stripe.secret-key:}") String secretKey,
                                @Value("${stripe.publishable-key:}") String publishableKey,
                                @Value("${stripe.webhook-secret:}") String webhookSecret,
                                @Value("${store.name:Online store}") String storeName) {
        this.secretKey = realKey(secretKey) ? secretKey.trim() : "";
        this.publishableKey = realKey(publishableKey) ? publishableKey.trim() : null;
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        this.storeName = storeName;
        if (this.secretKey.isEmpty() || this.publishableKey == null) {
            log.warn("STRIPE_SECRET_KEY and/or STRIPE_PUBLISHABLE_KEY are not set: card payments are off (cash on delivery still works if COD_ENABLED).");
        }
        if (this.webhookSecret.isEmpty()) {
            log.info("STRIPE_WEBHOOK_SECRET is not set: the /payment/webhook endpoint is disabled.");
        }
    }

    /** Real Stripe keys are long; placeholders such as "sk_test_xxx" from an example file count as unset. */
    static boolean realKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        String trimmed = key.trim();
        return trimmed.length() >= 20 && !trimmed.endsWith("xxx");
    }

    @Override
    public boolean isConfigured() {
        return !secretKey.isEmpty() && publishableKey != null;
    }

    @Override
    public boolean isWebhookConfigured() {
        return !webhookSecret.isEmpty();
    }

    @Override
    public String publishableKey() {
        return publishableKey;
    }

    private RequestOptions.RequestOptionsBuilder options() {
        if (secretKey.isEmpty()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Payments are not configured on the server.");
        }
        return RequestOptions.builder().setApiKey(secretKey).setMaxNetworkRetries(2);
    }

    @Override
    public PaymentIntentDetails createPaymentIntent(PaymentIntentCommand c) {
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(c.amountCents())
                .setCurrency(c.currency())
                .addAllowedPaymentMethodType(PaymentIntentCreateParams.AllowedPaymentMethodType.CARD)
                .setDescription(storeName + " order #" + c.orderId())
                .setReceiptEmail(c.receiptEmail())
                .putMetadata("order_id", String.valueOf(c.orderId()))
                .setShipping(PaymentIntentCreateParams.Shipping.builder()
                        .setName(c.shippingName())
                        .setPhone(c.shippingPhone())
                        .setAddress(PaymentIntentCreateParams.Shipping.Address.builder()
                                .setLine1(c.line1())
                                .setLine2(c.line2())
                                .setCity(c.city())
                                .setState(c.state())
                                .setPostalCode(c.postalCode())
                                .setCountry("US")
                                .build())
                        .build())
                .build();
        // The idempotency key makes a retried request return the same intent instead of creating a second one.
        RequestOptions requestOptions = options().setIdempotencyKey("order-" + c.orderId() + "-intent").build();
        try {
            return toDetails(PaymentIntent.create(params, requestOptions));
        } catch (StripeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Stripe refused to create the payment: " + e.getMessage());
        }
    }

    @Override
    public PaymentIntentDetails retrievePaymentIntent(String paymentIntentId) {
        PaymentIntentRetrieveParams params = PaymentIntentRetrieveParams.builder().addExpand("latest_charge").build();
        try {
            return toDetails(PaymentIntent.retrieve(paymentIntentId, params, options().build()));
        } catch (StripeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Could not read the payment from Stripe: " + e.getMessage());
        }
    }

    @Override
    public RefundDetails createRefund(String paymentIntentId, long amountCents, String idempotencyKey, String reason) {
        RefundCreateParams.Builder params = RefundCreateParams.builder()
                .setPaymentIntent(paymentIntentId)
                .setAmount(amountCents);
        if (reason != null && !reason.isBlank()) {
            params.putMetadata("reason", reason.length() > 450 ? reason.substring(0, 450) : reason);
        }
        try {
            Refund refund = Refund.create(params.build(), options().setIdempotencyKey(idempotencyKey).build());
            return new RefundDetails(refund.getId(), refund.getStatus(), refund.getFailureReason());
        } catch (StripeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Stripe refused the refund: " + e.getMessage());
        }
    }

    @Override
    public WebhookEvent parseWebhookEvent(String payload, String signatureHeader) {
        if (!isWebhookConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Webhook endpoint is not configured.");
        }
        Event event;
        try {
            event = Webhook.constructEvent(payload, signatureHeader, webhookSecret);
        } catch (SignatureVerificationException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid Stripe signature.");
        } catch (RuntimeException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Malformed webhook payload.");
        }

        EventDataObjectDeserializer deserializer = event.getDataObjectDeserializer();
        StripeObject object = deserializer.getObject().orElse(null);
        if (object == null) {
            // Event from a newer API version than this library: read it anyway, we only need ids.
            try {
                object = deserializer.deserializeUnsafe();
            } catch (EventDataObjectDeserializationException e) {
                log.warn("Could not read Stripe event {} of type {}", event.getId(), event.getType());
            }
        }
        String paymentIntentId = switch (object) {
            case PaymentIntent pi -> pi.getId();
            case Charge charge -> charge.getPaymentIntent();
            case Refund refund -> refund.getPaymentIntent();
            case null, default -> null;
        };
        return new WebhookEvent(event.getType(), paymentIntentId);
    }

    private PaymentIntentDetails toDetails(PaymentIntent pi) {
        Charge charge = pi.getLatestChargeObject();
        String chargeId = charge != null ? charge.getId() : pi.getLatestCharge();
        Charge.PaymentMethodDetails.Card card = charge != null && charge.getPaymentMethodDetails() != null
                ? charge.getPaymentMethodDetails().getCard() : null;
        return new PaymentIntentDetails(
                pi.getId(),
                pi.getClientSecret(),
                pi.getStatus(),
                pi.getAmount(),
                pi.getCurrency(),
                pi.getMetadata() != null ? pi.getMetadata().get("order_id") : null,
                pi.getLastPaymentError() != null ? pi.getLastPaymentError().getMessage() : null,
                chargeId,
                charge != null ? charge.getBalanceTransaction() : null,
                charge != null ? charge.getReceiptUrl() : null,
                card != null ? card.getBrand() : null,
                card != null ? card.getLast4() : null,
                card != null ? card.getExpMonth() : null,
                card != null ? card.getExpYear() : null,
                charge != null && charge.getAmountRefunded() != null ? charge.getAmountRefunded() : 0L);
    }
}
