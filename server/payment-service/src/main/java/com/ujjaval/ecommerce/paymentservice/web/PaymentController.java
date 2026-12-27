package com.ujjaval.ecommerce.paymentservice.web;

import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.*;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.gateway.PaymentGateway;
import com.ujjaval.ecommerce.paymentservice.service.OrderService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class PaymentController {

    private final OrderService orders;
    private final PaymentGateway gateway;

    public PaymentController(OrderService orders, PaymentGateway gateway) {
        this.orders = orders;
        this.gateway = gateway;
    }

    /** Stripe publishable key, currency and delivery options for the checkout page. */
    @GetMapping("/payment/config")
    public PaymentConfig config() {
        return orders.config();
    }

    /** Step 1 of checkout: price the bag on the server and open a Stripe PaymentIntent. */
    @PostMapping("/payment/intent")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatePaymentIntentResponse createPaymentIntent(@Valid @RequestBody CreatePaymentIntentRequest request,
                                                           Authentication authentication) {
        return orders.createPaymentIntent(request, username(authentication));
    }

    /** Checkout without a card: the order is placed now and paid in cash to the courier. Signed-in customers only. */
    @PostMapping("/payment/cash-on-delivery")
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView placeCashOrder(@Valid @RequestBody CreatePaymentIntentRequest request,
                                    Authentication authentication) {
        return orders.placeCashOrder(request, username(authentication));
    }

    /** What a discount code takes off the bag. Rate limited per client by the gateway (codes can be guessed). */
    @PostMapping("/payment/discounts/check")
    public DiscountCheckResponse checkDiscount(@Valid @RequestBody DiscountCheckRequest request,
                                               Authentication authentication) {
        return orders.checkDiscount(request, username(authentication));
    }

    /** Step 2 of checkout: after Stripe.js confirmed the card, verify with Stripe and finalise the order. */
    @PostMapping("/payment/confirm")
    public OrderView confirm(@Valid @RequestBody ConfirmPaymentRequest request) {
        return orders.confirmPayment(request);
    }

    /** Stripe calls this for payment outcomes and refunds, including ones made in the Stripe dashboard. */
    @PostMapping("/payment/webhook")
    public ResponseEntity<Void> webhook(@RequestBody String payload,
                                        @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        if (signature == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Missing Stripe-Signature header.");
        }
        orders.handleWebhook(gateway.parseWebhookEvent(payload, signature));
        return ResponseEntity.ok().build();
    }

    @GetMapping("/orders")
    public List<OrderView> myOrders(Authentication authentication) {
        return orders.ordersFor(authentication.getName());
    }

    @GetMapping("/orders/{id}")
    public OrderView myOrder(@PathVariable Long id, Authentication authentication) {
        return orders.orderFor(id, authentication.getName());
    }

    /** The customer cancels their own order; allowed until the store starts preparing it. */
    @PostMapping("/orders/{id}/cancel")
    public OrderView cancelMyOrder(@PathVariable Long id, Authentication authentication) {
        return orders.cancelMine(id, authentication.getName());
    }

    private static String username(Authentication authentication) {
        return authentication == null || authentication instanceof AnonymousAuthenticationToken
                ? null : authentication.getName();
    }
}
