package com.ujjaval.ecommerce.paymentservice.controller;

import com.ujjaval.ecommerce.paymentservice.dto.ConfirmPaymentRequest;
import com.ujjaval.ecommerce.paymentservice.dto.CreatePaymentIntentRequest;
import com.ujjaval.ecommerce.paymentservice.dto.CreatePaymentIntentResponse;
import com.ujjaval.ecommerce.paymentservice.dto.OrderResponse;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.security.JwtUsernameResolver;
import com.ujjaval.ecommerce.paymentservice.service.OrderService;
import com.ujjaval.ecommerce.paymentservice.service.PaymentGateway;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import java.util.List;
import java.util.Map;

@RestController
public class PaymentController {

    private final OrderService orderService;
    private final PaymentGateway paymentGateway;
    private final JwtUsernameResolver jwtUsernameResolver;

    public PaymentController(OrderService orderService, PaymentGateway paymentGateway,
                             JwtUsernameResolver jwtUsernameResolver) {
        this.orderService = orderService;
        this.paymentGateway = paymentGateway;
        this.jwtUsernameResolver = jwtUsernameResolver;
    }

    @GetMapping("/test")
    public ResponseEntity<?> test() {
        return ResponseEntity.ok(Map.of("status", "success", "paymentsConfigured", paymentGateway.isConfigured()));
    }

    /** Step 1 of checkout: price the cart on the server and open a Stripe PaymentIntent. */
    @PostMapping("/payment/intent")
    public ResponseEntity<CreatePaymentIntentResponse> createPaymentIntent(
            @Valid @RequestBody CreatePaymentIntentRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String username = jwtUsernameResolver.resolve(authorization).orElse(null);
        return ResponseEntity.status(HttpStatus.CREATED).body(orderService.createPaymentIntent(request, username));
    }

    /** Step 2 of checkout: after Stripe.js confirmed the card, verify with Stripe and finalise the order. */
    @PostMapping("/payment/confirm")
    public ResponseEntity<OrderResponse> confirmPayment(@Valid @RequestBody ConfirmPaymentRequest request) {
        try {
            return ResponseEntity.ok(orderService.confirmPayment(request));
        } catch (ObjectOptimisticLockingFailureException e) {
            // A webhook updated the order at the same moment; its result is just as valid, so re-read it.
            return ResponseEntity.ok(orderService.confirmPayment(request));
        }
    }

    /** Stripe calls this for asynchronous outcomes (e.g. a payment that settles after the browser was closed). */
    @PostMapping("/payment/webhook")
    public ResponseEntity<Void> webhook(@RequestBody String payload,
                                        @RequestHeader(value = "Stripe-Signature", required = false) String signature) {
        if (signature == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Missing Stripe-Signature header.");
        }
        orderService.handleWebhook(paymentGateway.parseWebhookEvent(payload, signature));
        return ResponseEntity.ok().build();
    }

    @GetMapping("/orders")
    public List<OrderResponse> myOrders(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return orderService.findOrdersForUser(requireUser(authorization));
    }

    @GetMapping("/orders/{orderId}")
    public OrderResponse myOrder(@PathVariable Long orderId,
                                 @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return orderService.findOrderForUser(orderId, requireUser(authorization));
    }

    private String requireUser(String authorization) {
        return jwtUsernameResolver.resolve(authorization)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Sign in to see your orders."));
    }
}
