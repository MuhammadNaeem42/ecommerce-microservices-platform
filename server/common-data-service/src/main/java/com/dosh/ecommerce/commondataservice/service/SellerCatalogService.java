package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.entity.Product;
import com.dosh.ecommerce.commondataservice.entity.Seller;
import com.dosh.ecommerce.commondataservice.exception.ApiException;
import com.dosh.ecommerce.commondataservice.repository.ProductRepository;
import com.dosh.ecommerce.commondataservice.repository.SellerRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * The marketplace side of the catalog: shops' details as seller-account-service sends them, and each seller's own
 * products. A seller manages only products of their own shop, and only while the shop is open (approved and not
 * suspended). A suspended shop's products are hidden, and come back when it is reinstated.
 */
@Service
@Transactional
public class SellerCatalogService {

    private final SellerRepository sellers;
    private final ProductRepository products;
    private final AdminCatalogService catalog;
    private final CatalogCache cache;
    private final LowStockAlerts lowStock;

    public SellerCatalogService(SellerRepository sellers, ProductRepository products, AdminCatalogService catalog,
                                CatalogCache cache, LowStockAlerts lowStock) {
        this.lowStock = lowStock;
        this.sellers = sellers;
        this.products = products;
        this.catalog = catalog;
        this.cache = cache;
    }

    /**
     * Stores the shop's current details; hides its products when it stops selling (closed, or on holiday) and shows
     * them again when it is back.
     */
    public void sync(Long id, SellerUpdate update) {
        Seller seller = sellers.findById(id).orElseGet(() -> new Seller(id));
        boolean wasSelling = seller.isSelling();
        if (!seller.update(update.ownerUsername(), update.name(), update.slug(), update.active(),
                Boolean.TRUE.equals(update.onHoliday()), Boolean.TRUE.equals(update.verified()))) {
            return;
        }
        sellers.save(seller);
        Instant now = Instant.now();
        if (wasSelling && !seller.isSelling()) {
            products.pauseForSeller(id, now);
        } else if (!wasSelling && seller.isSelling()) {
            products.resumeForSeller(id, now);
        }
        cache.invalidate();
    }

    // ---- the seller's own products ----

    @Transactional(readOnly = true)
    public PageResponse<AdminProductRow> list(String username, String q, Boolean active, Integer maxStock, int page, int size) {
        Seller seller = sellers.findByOwnerUsername(username).orElseThrow(SellerCatalogService::noShop);
        return catalog.listProducts(q, active, maxStock, String.valueOf(seller.getId()), page, size);
    }

    @Transactional(readOnly = true)
    public SellerSummary summary(String username) {
        Long id = sellers.findByOwnerUsername(username).orElseThrow(SellerCatalogService::noShop).getId();
        int threshold = lowStock.threshold();
        long all = products.countBySellerId(id);
        long forSale = products.countBySellerIdAndActiveTrue(id);
        return new SellerSummary(all, forSale, all - forSale, products.countBySellerIdAndActiveTrueAndStock(id, 0),
                products.countBySellerIdAndActiveTrueAndStockLessThanEqual(id, threshold), threshold,
                products.unitsSoldBySeller(id));
    }

    @Transactional(readOnly = true)
    public AdminProductDetail get(String username, Long id) {
        Seller seller = sellers.findByOwnerUsername(username).orElseThrow(SellerCatalogService::noShop);
        return catalog.detail(owned(products.findDetailedById(id).orElse(null), seller.getId()));
    }

    public AdminProductDetail create(String username, ProductRequest request) {
        return catalog.createProduct(request, open(username));
    }

    public AdminProductDetail update(String username, Long id, ProductRequest request) {
        // locks: the shop, then the product (the order a suspension takes them in), then reads both
        Long sellerId = sellers.lockByOwner(username).orElseThrow(SellerCatalogService::noShop);
        products.lockRow(id).orElseThrow(SellerCatalogService::productNotFound);
        checkOpen(sellers.findById(sellerId).orElseThrow(SellerCatalogService::noShop));
        return catalog.update(owned(products.findDetailedById(id).orElse(null), sellerId), request);
    }

    public void delete(String username, Long id) {
        Seller seller = open(username);
        owned(products.findById(id).orElse(null), seller.getId());
        catalog.deleteProduct(id);
    }

    /** For image uploads: the seller's shop must be open. */
    @Transactional(readOnly = true)
    public void checkCanUpload(String username) {
        checkOpen(sellers.findByOwnerUsername(username).orElseThrow(SellerCatalogService::noShop));
    }

    // ---- helpers ----

    private Seller open(String username) {
        Long id = sellers.lockByOwner(username).orElseThrow(SellerCatalogService::noShop);
        Seller seller = sellers.findById(id).orElseThrow(SellerCatalogService::noShop);
        checkOpen(seller);
        return seller;
    }

    private static void checkOpen(Seller seller) {
        if (!seller.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Your shop isn't open, so its products can't be changed.");
        }
    }

    private static Product owned(Product product, Long sellerId) {
        if (product == null || product.getSeller() == null || !product.getSeller().getId().equals(sellerId)) {
            throw productNotFound();
        }
        return product;
    }

    private static ApiException noShop() {
        return new ApiException(HttpStatus.FORBIDDEN,
                "You don't have a shop yet. If yours was just approved, try again in a minute.");
    }

    private static ApiException productNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Product not found.");
    }
}
