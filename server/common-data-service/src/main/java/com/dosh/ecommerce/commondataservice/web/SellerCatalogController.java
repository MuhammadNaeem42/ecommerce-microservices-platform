package com.dosh.ecommerce.commondataservice.web;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.service.AdminCatalogService;
import com.dosh.ecommerce.commondataservice.service.AdminCatalogService.Kind;
import com.dosh.ecommerce.commondataservice.service.ImageStorageService;
import com.dosh.ecommerce.commondataservice.service.SellerCatalogService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** A marketplace seller's own products. Signed in (see SecurityConfig); SellerCatalogService checks the shop. */
@RestController
@RequestMapping("/seller")
public class SellerCatalogController {

    private final SellerCatalogService sellers;
    private final AdminCatalogService catalog;
    private final ImageStorageService images;

    public SellerCatalogController(SellerCatalogService sellers, AdminCatalogService catalog, ImageStorageService images) {
        this.sellers = sellers;
        this.catalog = catalog;
        this.images = images;
    }

    @GetMapping("/products")
    public PageResponse<AdminProductRow> products(@RequestParam(defaultValue = "") String q,
                                                  @RequestParam(required = false) Boolean active,
                                                  @RequestParam(required = false) Integer maxStock,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size,
                                                  Authentication auth) {
        return sellers.list(auth.getName(), q, active, maxStock, page, size);
    }

    /** Counts for the seller's dashboard. */
    @GetMapping("/summary")
    public SellerSummary summary(Authentication auth) {
        return sellers.summary(auth.getName());
    }

    @GetMapping("/products/{id}")
    public AdminProductDetail product(@PathVariable Long id, Authentication auth) {
        return sellers.get(auth.getName(), id);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminProductDetail create(@Valid @RequestBody ProductRequest request, Authentication auth) {
        return sellers.create(auth.getName(), request);
    }

    @PutMapping("/products/{id}")
    public AdminProductDetail update(@PathVariable Long id, @Valid @RequestBody ProductRequest request,
                                     Authentication auth) {
        return sellers.update(auth.getName(), id, request);
    }

    @DeleteMapping("/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, Authentication auth) {
        sellers.delete(auth.getName(), id);
    }

    /** The departments, categories and brands a product can be filed under (the store sets these up). */
    @GetMapping("/{kind:departments|categories|brands}")
    public List<Choice> choices(@PathVariable String kind) {
        return catalog.choices(switch (kind) {
            case "departments" -> Kind.DEPARTMENT;
            case "categories" -> Kind.CATEGORY;
            default -> Kind.BRAND;
        });
    }

    @PostMapping(path = "/uploads", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public UploadResponse upload(@RequestParam("file") MultipartFile file, Authentication auth) {
        sellers.checkCanUpload(auth.getName());
        return new UploadResponse(images.store(file));
    }
}
