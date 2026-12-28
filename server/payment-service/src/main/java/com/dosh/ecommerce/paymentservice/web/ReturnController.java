package com.dosh.ecommerce.paymentservice.web;

import com.dosh.ecommerce.paymentservice.dto.ReturnDtos.*;
import com.dosh.ecommerce.paymentservice.service.ReturnService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Customers return items of their own delivered orders. */
@RestController
@RequestMapping("/orders/{orderId}/returns")
public class ReturnController {

    private final ReturnService returns;

    public ReturnController(ReturnService returns) {
        this.returns = returns;
    }

    @GetMapping
    public OrderReturns list(@PathVariable Long orderId, Authentication auth) {
        return returns.forCustomer(orderId, auth.getName());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ReturnView request(@PathVariable Long orderId, @Valid @RequestBody CreateReturnRequest request, Authentication auth) {
        return returns.request(orderId, auth.getName(), request);
    }

    @PostMapping("/{returnId}/withdraw")
    public ReturnView withdraw(@PathVariable Long orderId, @PathVariable Long returnId, Authentication auth) {
        return returns.withdraw(orderId, returnId, auth.getName());
    }
}
