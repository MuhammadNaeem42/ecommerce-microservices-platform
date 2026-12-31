package com.dosh.ecommerce.paymentservice.web;

import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.repository.CustomerOrderRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.EnumSet;
import java.util.Set;

/** Service-to-service: the catalog asks whether a customer received a product before accepting a review. */
@RestController
@RequestMapping("/internal/purchases")
public class InternalPurchaseController {

    /**
     * Orders that were placed. What counts is that the customer's package was delivered: a refund afterwards (the
     * item sent back) doesn't take that away, and someone who returned a product can say why.
     */
    private static final Set<PaymentStatus> PLACED = EnumSet.of(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED,
            PaymentStatus.CASH_DUE, PaymentStatus.REFUNDED);

    public record PurchaseCheck(boolean received) {
    }

    private final CustomerOrderRepository orders;

    public InternalPurchaseController(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @GetMapping("/check")
    public PurchaseCheck check(@RequestParam String username, @RequestParam Long productId) {
        return new PurchaseCheck(orders.hasReceived(username, productId, PLACED));
    }
}
