package com.dosh.ecommerce.commondataservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class CatalogDtos {

    private CatalogDtos() {
    }

    /** Images are either files uploaded to this service (/images/...) or absolute https URLs. */
    public static final String IMAGE_URL = "^(/images/[A-Za-z0-9._-]{1,120}|https?://[^\\s\"'<>]{1,480})$";
    /** Links are storefront paths or absolute http(s) URLs (never javascript: and the like). */
    public static final String LINK_URL = "^(/[^\\s\"'<>]{0,480}|https?://[^\\s\"'<>]{1,480})?$";

    // ---- storefront ----

    public record Ref(Long id, String name, String slug) {
    }

    /** rating: average of visible reviews (null when there are none). */
    public record ProductCard(Long id, String name, BigDecimal price, String imageUrl, String brand,
                              int stock, boolean inStock, BigDecimal rating, int reviewCount) {
    }

    /**
     * variants: the product's colours and sizes, each with its own stock (empty when it is sold as one item).
     * stock is then the total of the variants.
     */
    public record ProductDetail(Long id, String name, String description, BigDecimal price, List<String> images,
                                Ref brand, Ref department, Ref category, int stock, boolean inStock,
                                boolean active, List<ProductCard> related, BigDecimal rating, int reviewCount,
                                List<VariantView> variants, SizeGuide sizeGuide, Ref seller, boolean sellerVerified) {
    }

    /** A category's size chart: column headings, then one row per size. */
    public record SizeGuide(List<String> columns, List<List<String>> rows) {
    }

    /** "Email me when it's back". variantId: the colour/size wanted; leave it out for any. */
    public record StockAlertRequest(
            @NotNull(message = "Choose a product") Long productId,
            Long variantId,
            @NotBlank(message = "Enter your email") @Email(message = "Enter a valid email") @Size(max = 254) String email) {

        public StockAlertRequest {
            email = email == null ? null : email.strip(); // pasted addresses often carry spaces
        }
    }

    /** alreadyWaiting: this email was already on the list for it. */
    public record StockAlertResponse(boolean alreadyWaiting) {
    }

    /** One colour and/or size. color or size may be null when the product varies by only one of them. */
    public record VariantView(Long id, String color, String size, int stock, boolean inStock) {
    }

    // ---- reviews and wishlist ----

    public record Recommendations(List<ProductCard> items) {
    }

    /** Used by the shopping bag and by payment-service to price orders. */
    /** What the other services read about products (bag, checkout, saved items, reviews, discounts). */
    /** seller: the marketplace shop selling it, or null for the store's own products. */
    /** category: where the product is listed, kept on order items for marketplace commission by category. */
    public record ProductSummary(Long id, String name, BigDecimal price, String imageUrl, String brand,
                                 int stock, boolean active, BigDecimal rating, int reviewCount,
                                 List<VariantView> variants, Ref seller, Ref category) {
    }

    /** Sent by review-service whenever a product's visible reviews change. average is null with no reviews. */
    public record RatingUpdate(@DecimalMin("1.0") @DecimalMax("5.0") @Digits(integer = 1, fraction = 2) BigDecimal average,
                               @Min(0) int count) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    public record FacetValue(String id, String name, long count) {
    }

    public record Option(String id, String label) {
    }

    /** sizes and colors count products that have that size or colour in stock. */
    public record FilterResponse(List<FacetValue> departments, List<FacetValue> categories, List<FacetValue> brands,
                                 List<FacetValue> prices, List<FacetValue> sizes, List<FacetValue> colors,
                                 List<Option> sorts) {
    }

    public record Tile(Long id, String name, String slug, String imageUrl) {
    }

    public record BannerView(Long id, String title, String subtitle, String imageUrl, String linkUrl) {
    }

    public record HomeResponse(List<BannerView> banners, List<Tile> featuredCategories, List<Tile> featuredBrands,
                               List<ProductCard> newArrivals, List<ProductCard> bestSellers, long productCount) {
    }

    public record NavLink(String name, String slug, long count) {
    }

    public record NavDepartment(String name, String slug, List<NavLink> categories, List<NavLink> brands) {
    }

    public record SearchTerms(List<Ref> departments, List<Ref> categories, List<Ref> brands,
                              List<Pair> departmentCategories, List<Pair> departmentBrands,
                              List<String> productNames) {
        public record Pair(Ref first, Ref second) {
        }
    }

    // ---- administration ----

    public record TaxonomyRequest(
            @NotBlank(message = "Name is required") @Size(max = 80, message = "Name must be 80 characters or fewer")
            String name,
            @Pattern(regexp = IMAGE_URL, message = "Image must be an uploaded image or an http(s) URL") String imageUrl,
            Boolean featured,
            @Min(0) @Max(10000) Integer position,
            /** Categories only: the departments it is offered under (empty: every department; null: unchanged). */
            @Size(max = 100) List<@NotNull Long> departmentIds) {

        public TaxonomyRequest {
            featured = featured != null && featured;
            position = position == null ? 0 : position;
        }
    }

    /**
     * sizeGuide: categories only; null when there is none. departmentIds: categories only, the departments it is
     * offered under (empty: every department).
     */
    public record TaxonomyView(Long id, String name, String slug, String imageUrl, boolean featured, int position,
                               long productCount, SizeGuide sizeGuide, List<Long> departmentIds) {
    }

    /** Something a product can be filed under. departmentIds: for categories, as in TaxonomyView; null otherwise. */
    public record Choice(Long id, String name, String slug, List<Long> departmentIds) {
    }

    /** text: one row per line, headings first, values separated by tabs or commas. Empty removes the guide. */
    public record SizeGuideRequest(@Size(max = 12_000, message = "The size guide is too long") String text) {
    }

    public record ProductRequest(
            @NotBlank(message = "Name is required") @Size(max = 200) String name,
            @Size(max = 5000, message = "Description must be 5000 characters or fewer") String description,
            /** An existing brand; or leave it out and give brandName to add a new one (or reuse one of that name). */
            Long brandId,
            @Size(max = 80, message = "The brand's name must be 80 characters or fewer") String brandName,
            @NotNull(message = "Choose a department") Long departmentId,
            @NotNull(message = "Choose a category") Long categoryId,
            @NotNull(message = "Price is required") @DecimalMin(value = "0.01", message = "Price must be at least 0.01")
            @DecimalMax(value = "999999.99") @Digits(integer = 6, fraction = 2, message = "Use at most 2 decimals")
            BigDecimal price,
            @NotNull(message = "Stock is required") @Min(value = 0, message = "Stock cannot be negative")
            @Max(1_000_000) Integer stock,
            @NotEmpty(message = "Add at least one image") @Size(max = 8, message = "At most 8 images")
            List<@NotBlank @Pattern(regexp = IMAGE_URL, message = "Each image must be an uploaded image or an http(s) URL") String> images,
            Boolean active,
            @Size(max = 100, message = "At most 100 sizes and colours") List<@Valid @NotNull VariantRequest> variants) {

        public ProductRequest {
            active = active == null || active;
            variants = variants == null ? List.of() : variants;
        }
    }

    /**
     * A colour and/or size with its stock. id: an existing variant to change (keeps its sales history);
     * leave it out for a new one. With variants, the product's stock is their total.
     */
    public record VariantRequest(
            Long id,
            @Size(max = 30, message = "Colour must be 30 characters or fewer") String color,
            @Size(max = 20, message = "Size must be 20 characters or fewer") String size,
            @NotNull(message = "Stock is required") @Min(value = 0, message = "Stock cannot be negative")
            @Max(100_000) Integer stock) {
    }

    public record AdminVariantView(Long id, String color, String size, int stock, int soldCount) {
    }

    public record AdminProductRow(Long id, String name, String brand, String department, String category,
                                  BigDecimal price, int stock, int soldCount, boolean active, String imageUrl,
                                  Instant updatedAt, String seller) {
    }

    public record AdminProductDetail(Long id, String name, String description, Long brandId, Long departmentId,
                                     Long categoryId, BigDecimal price, int stock, int soldCount, boolean active,
                                     List<String> images, Instant createdAt, Instant updatedAt,
                                     List<AdminVariantView> variants, long waitingForStock, SellerView seller) {
    }

    /**
     * The marketplace shop selling a product. open: approved and not suspended. pausedWithShop: hidden only because
     * the shop is suspended or on holiday, so it comes back when the shop is back. onHoliday: the seller is away.
     */
    public record SellerView(Long id, String name, String slug, boolean open, boolean pausedWithShop, boolean onHoliday) {
    }

    /**
     * A seller's products at a glance, for their dashboard. lowStock: on sale with lowStockThreshold or fewer left
     * (the store's LOW_STOCK_THRESHOLD), sold-out ones included.
     */
    public record SellerSummary(long products, long forSale, long hidden, long outOfStock, long lowStock,
                                int lowStockThreshold, long unitsSold) {
    }

    /** A shop's current details, sent by seller-account-service. active: approved and not suspended. */
    public record SellerUpdate(
            @NotBlank @Size(max = 100) String ownerUsername,
            @NotBlank @Size(max = 60) String name,
            @NotBlank @Size(max = 70) @Pattern(regexp = "[a-z0-9]+(-[a-z0-9]+)*") String slug,
            boolean active,
            /** On holiday: products hidden until it is back (the seller can still change them). */
            Boolean onHoliday,
            Boolean verified) {
    }

    public record BannerRequest(
            @Size(max = 120) String title,
            @Size(max = 200) String subtitle,
            @NotBlank(message = "Image is required")
            @Pattern(regexp = IMAGE_URL, message = "Image must be an uploaded image or an http(s) URL") String imageUrl,
            @Pattern(regexp = LINK_URL, message = "Link must start with / or http(s)://") String linkUrl,
            @Min(0) @Max(10000) Integer position,
            Boolean active) {

        public BannerRequest {
            position = position == null ? 0 : position;
            active = active == null || active;
        }
    }

    public record AdminBannerView(Long id, String title, String subtitle, String imageUrl, String linkUrl,
                                  int position, boolean active) {
    }

    public record UploadResponse(String url) {
    }

    /**
     * lowStock: products sold as one item, and sizes/colours, down to the threshold or below (what runs out is a size,
     * not the product's total); lowStockItems: the lowest of them. outOfStock: products with nothing left at all.
     */
    public record InventorySummary(long products, long active, long outOfStock, long lowStock, int lowStockThreshold,
                                   List<LowStockRow> lowStockItems) {
    }

    /** option: the colour/size; null for a product sold as one item. */
    public record LowStockRow(Long productId, String name, String option, int stock) {
    }

    // ---- internal (payment-service) ----

    /** variantId: the colour/size to take from; required for products that have variants. */
    public record StockLine(@NotNull Long productId, Long variantId, @Min(1) @Max(1000) int quantity) {
    }

    public record ReserveRequest(@NotBlank @Size(max = 64) String orderRef,
                                 @NotEmpty @Size(max = 100) List<@Valid StockLine> items) {
    }

    public record ReleaseRequest(@NotBlank @Size(max = 64) String orderRef) {
    }

    /** Returned items to put back in stock; returnRef makes the call idempotent. */
    public record RestockRequest(@NotBlank @Size(max = 64) String returnRef, @NotBlank @Size(max = 64) String orderRef,
                                 @NotEmpty @Size(max = 100) List<@Valid StockLine> items) {
    }

    public record StockResult(String orderRef, String status) {
    }
}
