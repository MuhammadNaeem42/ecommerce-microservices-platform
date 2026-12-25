package com.ujjaval.ecommerce.paymentservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stripe.Stripe;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Charge;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.PaymentIntentCreateParams;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class StripePaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(StripePaymentGateway.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String secretKey;
    private final String webhookSecret;

    public StripePaymentGateway(@Value("${stripe.secret-key:}") String secretKey,
                                @Value("${stripe.webhook-secret:}") String webhookSecret) {
        this.secretKey = secretKey == null ? "" : secretKey.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        Stripe.setMaxNetworkRetries(2);
        if (this.secretKey.isEmpty()) {
            log.warn("STRIPE_SECRET_KEY is not set: checkout will be refused until it is configured.");
        }
        if (this.webhookSecret.isEmpty()) {
            log.info("STRIPE_WEBHOOK_SECRET is not set: the /payment/webhook endpoint is disabled.");
        }
    }

    @Override
    public boolean isConfigured() {
        return !secretKey.isEmpty();
    }

    @Override
    public boolean isWebhookConfigured() {
        return !webhookSecret.isEmpty();
    }

    private RequestOptions.RequestOptionsBuilder options() {
        if (!isConfigured()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Payments are not configured on the server (STRIPE_SECRET_KEY is missing).");
        }
        return RequestOptions.builder().setApiKey(secretKey);
    }

    @Override
    public PaymentIntentDetails createPaymentIntent(PaymentIntentCommand c) {
        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(c.getAmountCents())
                .setCurrency(c.getCurrency())
                .addPaymentMethodType("card")
                .setDescription("Shoppers order #" + c.getOrderId())
                .setReceiptEmail(c.getReceiptEmail())
                .putMetadata("order_id", String.valueOf(c.getOrderId()))
                .setShipping(PaymentIntentCreateParams.Shipping.builder()
                        .setName(c.getShippingName())
                        .setPhone(c.getShippingPhone())
                        .setAddress(PaymentIntentCreateParams.Shipping.Address.builder()
                                .setLine1(c.getLine1())
                                .setLine2(c.getLine2())
                                .setCity(c.getCity())
                                .setState(c.getState())
                                .setPostalCode(c.getPostalCode())
                                .setCountry("US")
                                .build())
                        .build())
                .build();

        // The idempotency key makes a retried request return the same intent instead of creating a second one.
        RequestOptions requestOptions = options().setIdempotencyKey("order-" + c.getOrderId() + "-intent").build();
        try {
            return toDetails(PaymentIntent.create(params, requestOptions));
        } catch (StripeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Stripe refused to create the payment: " + e.getMessage(), e);
        }
    }

    @Override
    public PaymentIntentDetails retrievePaymentIntent(String paymentIntentId) {
        try {
            return toDetails(PaymentIntent.retrieve(paymentIntentId, options().build()));
        } catch (StripeException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Could not read the payment from Stripe: " + e.getMessage(), e);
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

        String paymentIntentId = null;
        String rawJson = event.getDataObjectDeserializer().getRawJson();
        if (rawJson != null) {
            try {
                JsonNode object = JSON.readTree(rawJson);
                if ("payment_intent".equals(object.path("object").asText())) {
                    paymentIntentId = object.path("id").asText(null);
                }
            } catch (JsonProcessingException e) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Malformed webhook payload.");
            }
        }
        return new WebhookEvent(event.getType(), paymentIntentId);
    }

    private PaymentIntentDetails toDetails(PaymentIntent pi) {
        PaymentIntentDetails.PaymentIntentDetailsBuilder b = PaymentIntentDetails.builder()
                .id(pi.getId())
                .clientSecret(pi.getClientSecret())
                .status(pi.getStatus())
                .amount(pi.getAmount())
                .currency(pi.getCurrency())
                .orderIdMetadata(pi.getMetadata() != null ? pi.getMetadata().get("order_id") : null)
                .lastErrorMessage(pi.getLastPaymentError() != null ? pi.getLastPaymentError().getMessage() : null);

        Charge charge = latestCharge(pi);
        if (charge != null) {
            b.chargeId(charge.getId())
                    .balanceTransactionId(charge.getBalanceTransaction())
                    .receiptUrl(charge.getReceiptUrl());
            if (charge.getPaymentMethodDetails() != null && charge.getPaymentMethodDetails().getCard() != null) {
                Charge.PaymentMethodDetails.Card card = charge.getPaymentMethodDetails().getCard();
                b.cardBrand(card.getBrand())
                        .cardLast4(card.getLast4())
                        .cardExpMonth(card.getExpMonth())
                        .cardExpYear(card.getExpYear());
            }
        }
        return b.build();
    }

    private Charge latestCharge(PaymentIntent pi) {
        if (pi.getCharges() == null || pi.getCharges().getData() == null || pi.getCharges().getData().isEmpty()) {
            return null;
        }
        List<Charge> charges = pi.getCharges().getData();
        // Stripe lists charges newest first.
        return charges.get(0);
    }
}
