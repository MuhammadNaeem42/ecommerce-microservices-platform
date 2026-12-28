package com.dosh.ecommerce.notificationservice.web;

import com.dosh.ecommerce.notificationservice.dto.NotificationDtos.*;
import com.dosh.ecommerce.notificationservice.entity.EmailStatus;
import com.dosh.ecommerce.notificationservice.service.EmailOutbox;
import org.springframework.web.bind.annotation.*;

/** What was emailed to customers, for admins. */
@RestController
@RequestMapping("/admin/emails")
public class AdminEmailController {

    private final EmailOutbox outbox;

    public AdminEmailController(EmailOutbox outbox) {
        this.outbox = outbox;
    }

    @GetMapping
    public PageResponse<EmailRow> list(@RequestParam(required = false) EmailStatus status,
                                       @RequestParam(required = false) String q,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "25") int size) {
        return outbox.search(status, q, page, size);
    }

    @GetMapping("/summary")
    public EmailSummary summary() {
        return outbox.summary();
    }

    @GetMapping("/{id}")
    public EmailDetail detail(@PathVariable Long id) {
        return outbox.detail(id);
    }

    @PostMapping("/{id}/retry")
    public EmailRow retry(@PathVariable Long id) {
        return outbox.retry(id);
    }
}
