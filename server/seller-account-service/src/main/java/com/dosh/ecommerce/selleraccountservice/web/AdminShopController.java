package com.dosh.ecommerce.selleraccountservice.web;

import com.dosh.ecommerce.selleraccountservice.dto.ShopDtos.*;
import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import com.dosh.ecommerce.selleraccountservice.service.ShopService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Seller applications and shops, for the store's admins (ADMIN role, see SecurityConfig). */
@RestController
@RequestMapping("/admin/sellers")
public class AdminShopController {

    private final ShopService shops;

    public AdminShopController(ShopService shops) {
        this.shops = shops;
    }

    @GetMapping
    public PageResponse<AdminShopRow> list(@RequestParam(required = false) ShopStatus status,
                                           @RequestParam(required = false) String q,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "25") int size) {
        return shops.list(status, q, page, size);
    }

    @GetMapping("/counts")
    public ShopCounts counts() {
        return shops.counts();
    }

    @GetMapping("/{id}")
    public AdminShop get(@PathVariable Long id) {
        return shops.get(id);
    }

    @PostMapping("/{id}/approve")
    public AdminShop approve(@PathVariable Long id, Authentication auth) {
        return shops.approve(id, auth.getName());
    }

    @PostMapping("/{id}/reject")
    public AdminShop reject(@PathVariable Long id, @Valid @RequestBody DecisionRequest request, Authentication auth) {
        return shops.reject(id, request.reason(), auth.getName());
    }

    @PostMapping("/{id}/suspend")
    public AdminShop suspend(@PathVariable Long id, @Valid @RequestBody DecisionRequest request, Authentication auth) {
        return shops.suspend(id, request.reason(), auth.getName());
    }

    @PostMapping("/{id}/reinstate")
    public AdminShop reinstate(@PathVariable Long id, Authentication auth) {
        return shops.reinstate(id, auth.getName());
    }

    /** The shop's identity documents are in order: it gets the Verified badge and can be paid out. */
    @PostMapping("/{id}/verify")
    public AdminShop verify(@PathVariable Long id, Authentication auth) {
        return shops.verify(id, auth.getName());
    }

    @PostMapping("/{id}/verification/reject")
    public AdminShop rejectVerification(@PathVariable Long id, @Valid @RequestBody DecisionRequest request, Authentication auth) {
        return shops.rejectVerification(id, request.reason(), auth.getName());
    }

    @GetMapping("/{id}/documents/{documentId}/file")
    public ResponseEntity<byte[]> documentFile(@PathVariable Long id, @PathVariable Long documentId) {
        return DocumentResponses.download(shops.adminDocumentFile(id, documentId));
    }
}
