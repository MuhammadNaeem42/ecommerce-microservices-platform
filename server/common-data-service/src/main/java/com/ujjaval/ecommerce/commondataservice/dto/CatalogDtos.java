package com.ujjaval.ecommerce.commondataservice.dto;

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

    public record ProductDetail(Long id, String name, String description, BigDecimal price, List<String> images,
                                Ref brand, Ref department, Ref category, int stock, boolean inStock,
                                boolean active, List<ProductCard> related, BigDecimal rating, int reviewCount) {
    }

    // ---- reviews and wishlist ----

    public record ReviewView(Long id, String author, int rating, String title, String body, boolean hidden,
                             Instant createdAt, Instant updatedAt) {
    }

    /** distribution[0] is the number of 1-star reviews, distribution[4] of 5-star ones. */
    public record ReviewSummary(BigDecimal average, long count, long[] distribution) {
    }

    public record ReviewPage(ReviewSummary summary, List<ReviewView> items, long total, int page, int size) {
    }

    /** canReview: the customer received this product (or already reviewed it); reason explains a no. */
    public record ReviewEligibility(boolean canReview, String reason, ReviewView review) {
    }

    public record ReviewRequest(
            @NotNull(message = "Choose a rating") @Min(value = 1, message = "Choose 1 to 5 stars")
            @Max(value = 5, message = "Choose 1 to 5 stars") Integer rating,
            @Size(max = 120, message = "At most 120 characters") String title,
            @Size(max = 2000, message = "At most 2000 characters") String body) {
    }

    /** username: the account (admins only); author: the public name shown with the review. */
    public record AdminReviewView(Long id, Long productId, String productName, String username, String author,
                                  int rating, String title, String body, boolean hidden, Instant createdAt) {
    }

    public record ReviewVisibilityRequest(@NotNull Boolean hidden) {
    }

    public record Recommendations(List<ProductCard> items) {
    }

    /** Used by the shopping bag and by payment-service to price orders. */
    public record ProductSummary(Long id, String name, BigDecimal price, String imageUrl, String brand,
                                 int stock, boolean active) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    public record FacetValue(String id, String name, long count) {
    }

    public record Option(String id, String label) {
    }

    public record FilterResponse(List<FacetValue> departments, List<FacetValue> categories, List<FacetValue> brands,
                                 List<FacetValue> prices, List<Option> sorts) {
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
            @Min(0) @Max(10000) Integer position) {

        public TaxonomyRequest {
            featured = featured != null && featured;
            position = position == null ? 0 : position;
        }
    }

    public record TaxonomyView(Long id, String name, String slug, String imageUrl, boolean featured, int position,
                               long productCount) {
    }

    public record ProductRequest(
            @NotBlank(message = "Name is required") @Size(max = 200) String name,
            @Size(max = 5000, message = "Description must be 5000 characters or fewer") String description,
            @NotNull(message = "Choose a brand") Long brandId,
            @NotNull(message = "Choose a department") Long departmentId,
            @NotNull(message = "Choose a category") Long categoryId,
            @NotNull(message = "Price is required") @DecimalMin(value = "0.01", message = "Price must be at least 0.01")
            @DecimalMax(value = "999999.99") @Digits(integer = 6, fraction = 2, message = "Use at most 2 decimals")
            BigDecimal price,
            @NotNull(message = "Stock is required") @Min(value = 0, message = "Stock cannot be negative")
            @Max(1_000_000) Integer stock,
            @NotEmpty(message = "Add at least one image") @Size(max = 8, message = "At most 8 images")
            List<@NotBlank @Pattern(regexp = IMAGE_URL, message = "Each image must be an uploaded image or an http(s) URL") String> images,
            Boolean active) {

        public ProductRequest {
            active = active == null || active;
        }
    }

    public record AdminProductRow(Long id, String name, String brand, String department, String category,
                                  BigDecimal price, int stock, int soldCount, boolean active, String imageUrl,
                                  Instant updatedAt) {
    }

    public record AdminProductDetail(Long id, String name, String description, Long brandId, Long departmentId,
                                     Long categoryId, BigDecimal price, int stock, int soldCount, boolean active,
                                     List<String> images, Instant createdAt, Instant updatedAt) {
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

    public record InventorySummary(long products, long active, long outOfStock, long lowStock, int lowStockThreshold,
                                   List<AdminProductRow> lowStockProducts) {
    }

    // ---- internal (payment-service) ----

    public record StockLine(@NotNull Long productId, @Min(1) @Max(1000) int quantity) {
    }

    public record ReserveRequest(@NotBlank @Size(max = 64) String orderRef,
                                 @NotEmpty @Size(max = 100) List<@Valid StockLine> items) {
    }

    public record ReleaseRequest(@NotBlank @Size(max = 64) String orderRef) {
    }

    public record StockResult(String orderRef, String status) {
    }
}
