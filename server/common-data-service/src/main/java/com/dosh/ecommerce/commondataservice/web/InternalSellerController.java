package com.dosh.ecommerce.commondataservice.web;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.SellerUpdate;
import com.dosh.ecommerce.commondataservice.service.SellerCatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Shops' details from seller-account-service (internal key only, see SecurityConfig). */
@RestController
@RequestMapping("/internal/sellers")
public class InternalSellerController {

    private final SellerCatalogService sellers;

    public InternalSellerController(SellerCatalogService sellers) {
        this.sellers = sellers;
    }

    @PutMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable Long id, @Valid @RequestBody SellerUpdate request) {
        sellers.sync(id, request);
    }
}
