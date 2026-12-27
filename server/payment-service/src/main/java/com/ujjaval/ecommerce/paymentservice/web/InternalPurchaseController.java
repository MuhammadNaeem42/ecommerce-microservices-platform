package com.ujjaval.ecommerce.paymentservice.web;

import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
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

    /** Fully refunded orders do not count: the item was most likely sent back. */
    private static final Set<PaymentStatus> KEPT = EnumSet.of(PaymentStatus.PAID, PaymentStatus.PARTIALLY_REFUNDED,
            PaymentStatus.CASH_DUE);

    public record PurchaseCheck(boolean received) {
    }

    private final CustomerOrderRepository orders;

    public InternalPurchaseController(CustomerOrderRepository orders) {
        this.orders = orders;
    }

    @GetMapping("/check")
    public PurchaseCheck check(@RequestParam String username, @RequestParam Long productId) {
        return new PurchaseCheck(orders.hasReceived(username, productId, KEPT));
    }
}
