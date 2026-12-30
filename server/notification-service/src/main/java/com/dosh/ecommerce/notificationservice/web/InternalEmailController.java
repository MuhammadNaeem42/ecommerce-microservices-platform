package com.dosh.ecommerce.notificationservice.web;

import com.dosh.ecommerce.notificationservice.dto.NotificationDtos.*;
import com.dosh.ecommerce.notificationservice.service.EmailOutbox;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Emails asked for by the other services (internal key only). */
@RestController
@RequestMapping("/internal/emails")
public class InternalEmailController {

    private final EmailOutbox outbox;

    public InternalEmailController(EmailOutbox outbox) {
        this.outbox = outbox;
    }

    @PostMapping("/order")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued order(@Valid @RequestBody OrderEmailRequest request) {
        return outbox.queueOrderEmail(request);
    }

    @PostMapping("/seller-order")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued sellerOrder(@Valid @RequestBody SellerOrderEmailRequest request) {
        return outbox.queueSellerOrderEmail(request);
    }

    @PostMapping("/payout")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued payout(@Valid @RequestBody PayoutEmailRequest request) {
        return outbox.queuePayoutEmail(request);
    }

    @PostMapping("/return")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued returnDecision(@Valid @RequestBody ReturnEmailRequest request) {
        return outbox.queueReturnEmail(request);
    }

    @PostMapping("/back-in-stock")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued backInStock(@Valid @RequestBody BackInStockEmailRequest request) {
        return outbox.queueBackInStock(request);
    }

    @PostMapping("/low-stock")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued lowStock(@Valid @RequestBody LowStockEmailRequest request) {
        return outbox.queueLowStock(request);
    }

    @PostMapping("/seller")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued seller(@Valid @RequestBody SellerEmailRequest request) {
        return outbox.queueSellerEmail(request);
    }

    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public EmailQueued passwordReset(@Valid @RequestBody PasswordResetEmailRequest request) {
        return outbox.queuePasswordReset(request);
    }
}
