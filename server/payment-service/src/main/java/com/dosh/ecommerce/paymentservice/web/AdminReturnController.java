package com.dosh.ecommerce.paymentservice.web;

import com.dosh.ecommerce.paymentservice.dto.OrderDtos.PageResponse;
import com.dosh.ecommerce.paymentservice.dto.ReturnDtos.*;
import com.dosh.ecommerce.paymentservice.entity.ReturnStatus;
import com.dosh.ecommerce.paymentservice.service.ReturnService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Return requests, for admins: approve, reject, refund. */
@RestController
@RequestMapping("/admin/returns")
public class AdminReturnController {

    private final ReturnService returns;

    public AdminReturnController(ReturnService returns) {
        this.returns = returns;
    }

    @GetMapping
    public PageResponse<ReturnRow> list(@RequestParam(required = false) ReturnStatus status,
                                        @RequestParam(required = false) Long orderId,
                                        @RequestParam(required = false) String q,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "25") int size) {
        return returns.search(status, orderId, q, page, size);
    }

    @GetMapping("/counts")
    public ReturnCounts counts() {
        return returns.counts();
    }

    @GetMapping("/{id}")
    public AdminReturnView detail(@PathVariable Long id) {
        return returns.detail(id);
    }

    @PostMapping("/{id}/approve")
    public AdminReturnView approve(@PathVariable Long id, @Valid @RequestBody ApproveRequest request, Authentication auth) {
        return returns.approve(id, request.note(), auth.getName());
    }

    @PostMapping("/{id}/reject")
    public AdminReturnView reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request, Authentication auth) {
        return returns.reject(id, request.note(), auth.getName());
    }

    @PostMapping("/{id}/refund")
    public AdminReturnView refund(@PathVariable Long id, @Valid @RequestBody RefundReturnRequest request, Authentication auth) {
        return returns.refund(id, request.amount(), request.restock(), auth.getName());
    }
}
