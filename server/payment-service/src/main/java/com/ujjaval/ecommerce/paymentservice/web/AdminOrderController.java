package com.ujjaval.ecommerce.paymentservice.web;

import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.*;
import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.service.AdminOrderService;
import com.ujjaval.ecommerce.paymentservice.service.StatsService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Order administration. Every route requires the ADMIN role (see SecurityConfig). */
@RestController
@RequestMapping("/admin")
public class AdminOrderController {

    private final AdminOrderService admin;
    private final StatsService stats;

    public AdminOrderController(AdminOrderService admin, StatsService stats) {
        this.admin = admin;
        this.stats = stats;
    }

    @GetMapping("/orders")
    public PageResponse<OrderRow> list(@RequestParam(defaultValue = "") String q,
                                       @RequestParam(required = false) PaymentStatus paymentStatus,
                                       @RequestParam(required = false) FulfillmentStatus fulfillmentStatus,
                                       @RequestParam(defaultValue = "false") boolean includeUnpaid,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return admin.list(q, paymentStatus, fulfillmentStatus, includeUnpaid, page, size);
    }

    @GetMapping("/orders/{id}")
    public OrderView get(@PathVariable Long id) {
        return admin.get(id);
    }

    @PatchMapping("/orders/{id}/fulfillment")
    public OrderView fulfillment(@PathVariable Long id, @Valid @RequestBody FulfillmentRequest request) {
        return admin.updateFulfillment(id, request);
    }

    @PostMapping("/orders/{id}/refunds")
    public OrderView refund(@PathVariable Long id, @Valid @RequestBody RefundRequest request,
                            Authentication authentication) {
        return admin.refund(id, request, authentication.getName());
    }

    @PostMapping("/orders/{id}/cancel")
    public OrderView cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request,
                            Authentication authentication) {
        return admin.cancel(id, request, authentication.getName());
    }

    @PostMapping("/orders/{id}/cash-received")
    public OrderView cashReceived(@PathVariable Long id, Authentication authentication) {
        return admin.recordCashReceived(id, authentication.getName());
    }

    @GetMapping("/stats")
    public SalesStats stats(@RequestParam(defaultValue = "30") int days,
                            @RequestParam(required = false) String timeZone) {
        return stats.stats(days, timeZone);
    }
}
