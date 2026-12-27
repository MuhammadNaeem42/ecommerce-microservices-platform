package com.dosh.ecommerce.commondataservice.web;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.RatingUpdate;
import com.dosh.ecommerce.commondataservice.service.AdminCatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Called by review-service with the shared X-Internal-Api-Key header. */
@RestController
@RequestMapping("/internal/products")
public class InternalProductController {

    private final AdminCatalogService catalog;

    public InternalProductController(AdminCatalogService catalog) {
        this.catalog = catalog;
    }

    /** The product's rating as review-service computed it. A product deleted since is ignored. */
    @PutMapping("/{id}/rating")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rating(@PathVariable Long id, @Valid @RequestBody RatingUpdate update) {
        catalog.setRating(id, update.average(), update.count());
    }
}
