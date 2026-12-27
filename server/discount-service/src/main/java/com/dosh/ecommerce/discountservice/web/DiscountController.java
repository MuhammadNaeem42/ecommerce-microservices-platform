package com.dosh.ecommerce.discountservice.web;

import com.dosh.ecommerce.discountservice.dto.DiscountDtos.*;
import com.dosh.ecommerce.discountservice.service.DiscountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class DiscountController {

    private final DiscountService discounts;

    public DiscountController(DiscountService discounts) {
        this.discounts = discounts;
    }

    /** Storefront: what a code takes off the bag. Rate limited per client by the gateway (codes can be guessed). */
    @PostMapping("/check")
    public CheckResponse check(@Valid @RequestBody CheckRequest request, Authentication auth) {
        String username = auth == null || auth instanceof AnonymousAuthenticationToken ? null : auth.getName();
        return discounts.check(request, username);
    }

    // ---- payment-service ----

    @PostMapping("/internal/quote")
    public Quote quote(@Valid @RequestBody QuoteRequest r) {
        return discounts.quote(r.code(), r.subtotalCents(), r.email(), r.username());
    }

    @PostMapping("/internal/redemptions")
    public Quote redeem(@Valid @RequestBody RedeemRequest r) {
        return discounts.redeem(r);
    }

    @PostMapping("/internal/redemptions/{orderRef}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@PathVariable String orderRef) {
        discounts.confirm(orderRef);
    }

    @PostMapping("/internal/redemptions/{orderRef}/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable String orderRef) {
        discounts.release(orderRef);
    }

    // ---- administration ----

    @GetMapping("/admin/discounts")
    public List<DiscountView> list() {
        return discounts.list();
    }

    @PostMapping("/admin/discounts")
    @ResponseStatus(HttpStatus.CREATED)
    public DiscountView create(@Valid @RequestBody DiscountRequest request) {
        return discounts.create(request);
    }

    @PutMapping("/admin/discounts/{id}")
    public DiscountView update(@PathVariable Long id, @Valid @RequestBody DiscountRequest request) {
        return discounts.update(id, request);
    }

    @DeleteMapping("/admin/discounts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        discounts.delete(id);
    }
}
