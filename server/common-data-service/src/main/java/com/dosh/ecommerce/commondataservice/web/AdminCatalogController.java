package com.dosh.ecommerce.commondataservice.web;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.service.AdminCatalogService;
import com.dosh.ecommerce.commondataservice.service.AdminCatalogService.Kind;
import com.dosh.ecommerce.commondataservice.service.ImageStorageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Catalog administration. Every route requires the ADMIN role (see SecurityConfig). */
@RestController
@RequestMapping("/admin")
public class AdminCatalogController {

    private final AdminCatalogService admin;
    private final ImageStorageService images;

    public AdminCatalogController(AdminCatalogService admin, ImageStorageService images) {
        this.admin = admin;
        this.images = images;
    }

    // departments | categories | brands
    @GetMapping("/{kind:departments|categories|brands}")
    public List<TaxonomyView> list(@PathVariable String kind) {
        return admin.listTaxonomy(kind(kind));
    }

    @PostMapping("/{kind:departments|categories|brands}")
    @ResponseStatus(HttpStatus.CREATED)
    public TaxonomyView create(@PathVariable String kind, @Valid @RequestBody TaxonomyRequest request) {
        return admin.createTaxonomy(kind(kind), request);
    }

    @PutMapping("/{kind:departments|categories|brands}/{id}")
    public TaxonomyView update(@PathVariable String kind, @PathVariable Long id,
                               @Valid @RequestBody TaxonomyRequest request) {
        return admin.updateTaxonomy(kind(kind), id, request);
    }

    @PutMapping("/categories/{id}/size-guide")
    public TaxonomyView sizeGuide(@PathVariable Long id, @Valid @RequestBody SizeGuideRequest request) {
        return admin.updateSizeGuide(id, request.text());
    }

    @DeleteMapping("/{kind:departments|categories|brands}/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String kind, @PathVariable Long id) {
        admin.deleteTaxonomy(kind(kind), id);
    }

    // products
    @GetMapping("/products")
    public PageResponse<AdminProductRow> products(@RequestParam(defaultValue = "") String q,
                                                  @RequestParam(required = false) Boolean active,
                                                  @RequestParam(required = false) Integer maxStock,
                                                  @RequestParam(required = false) String seller,
                                                  @RequestParam(defaultValue = "0") int page,
                                                  @RequestParam(defaultValue = "20") int size) {
        return admin.listProducts(q, active, maxStock, seller, page, size);
    }

    @GetMapping("/products/{id}")
    public AdminProductDetail product(@PathVariable Long id) {
        return admin.getProduct(id);
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminProductDetail createProduct(@Valid @RequestBody ProductRequest request) {
        return admin.createProduct(request);
    }

    @PutMapping("/products/{id}")
    public AdminProductDetail updateProduct(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return admin.updateProduct(id, request);
    }

    @DeleteMapping("/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteProduct(@PathVariable Long id) {
        admin.deleteProduct(id);
    }

    @GetMapping("/inventory")
    public InventorySummary inventory(@RequestParam(required = false) Integer lowStockThreshold) {
        return admin.inventory(lowStockThreshold);
    }

    // home page banners
    @GetMapping("/banners")
    public List<AdminBannerView> banners() {
        return admin.listBanners();
    }

    @PostMapping("/banners")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminBannerView createBanner(@Valid @RequestBody BannerRequest request) {
        return admin.createBanner(request);
    }

    @PutMapping("/banners/{id}")
    public AdminBannerView updateBanner(@PathVariable Long id, @Valid @RequestBody BannerRequest request) {
        return admin.updateBanner(id, request);
    }

    @DeleteMapping("/banners/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBanner(@PathVariable Long id) {
        admin.deleteBanner(id);
    }

    // image upload
    @PostMapping(path = "/uploads", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    public UploadResponse upload(@RequestParam("file") MultipartFile file) {
        return new UploadResponse(images.store(file));
    }

    private static Kind kind(String path) {
        return switch (path) {
            case "departments" -> Kind.DEPARTMENT;
            case "categories" -> Kind.CATEGORY;
            default -> Kind.BRAND;
        };
    }
}
