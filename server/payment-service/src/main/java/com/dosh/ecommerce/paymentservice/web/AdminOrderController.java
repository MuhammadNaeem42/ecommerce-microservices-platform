package com.dosh.ecommerce.paymentservice.web;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.*;
import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.PaymentStatus;
import com.dosh.ecommerce.paymentservice.service.AdminOrderService;
import com.dosh.ecommerce.paymentservice.service.OrderExport;
import com.dosh.ecommerce.paymentservice.service.StatsService;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Order administration. Every route requires the ADMIN role (see SecurityConfig). */
@RestController
@RequestMapping("/admin")
public class AdminOrderController {

    private final AdminOrderService admin;
    private final StatsService stats;
    private final OrderExport export;

    public AdminOrderController(AdminOrderService admin, StatsService stats, OrderExport export) {
        this.admin = admin;
        this.stats = stats;
        this.export = export;
    }

    /** The orders matching the list's filters, created between from and to (days, both included), as CSV. */
    @GetMapping("/orders/export")
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "ORDERS") OrderExport.Kind kind,
                                         @RequestParam(defaultValue = "") String q,
                                         @RequestParam(required = false) PaymentStatus paymentStatus,
                                         @RequestParam(required = false) FulfillmentStatus fulfillmentStatus,
                                         @RequestParam(defaultValue = "false") boolean includeUnpaid,
                                         @RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to,
                                         @RequestParam(required = false) String timeZone) {
        OrderExport.Export file = export.export(kind, q, paymentStatus, fulfillmentStatus, includeUnpaid, from, to, timeZone);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.filename()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Order-Count", String.valueOf(file.orders()))
                .body(file.content());
    }

    @GetMapping("/orders")
    public PageResponse<OrderRow> list(@RequestParam(defaultValue = "") String q,
                                       @RequestParam(required = false) PaymentStatus paymentStatus,
                                       @RequestParam(required = false) FulfillmentStatus fulfillmentStatus,
                                       @RequestParam(defaultValue = "false") boolean includeUnpaid,
                                       @RequestParam(defaultValue = "") String seller,
                                       @RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size) {
        return admin.list(q, paymentStatus, fulfillmentStatus, includeUnpaid, seller, page, size);
    }

    @GetMapping("/orders/{id}")
    public OrderView get(@PathVariable Long id) {
        return admin.get(id);
    }

    @PatchMapping("/orders/{id}/fulfillment")
    public OrderView fulfillment(@PathVariable Long id, @Valid @RequestBody FulfillmentRequest request) {
        return admin.updateFulfillment(id, request);
    }

    /** One package of the order: any step, with its courier and tracking number. */
    @PatchMapping("/orders/{id}/packages/{packageId}")
    public OrderView updatePackage(@PathVariable Long id, @PathVariable Long packageId,
                                   @Valid @RequestBody PackageStatusRequest request) {
        return admin.updatePackage(id, packageId, request);
    }

    @PostMapping("/orders/{id}/packages/{packageId}/reject")
    public OrderView rejectPackage(@PathVariable Long id, @PathVariable Long packageId,
                                   @Valid @RequestBody RejectRequest request, Authentication authentication) {
        return admin.rejectPackage(id, packageId, request, authentication.getName());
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
