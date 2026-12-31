package com.dosh.ecommerce.reviewservice.service;

import java.util.Set;
import java.util.LinkedHashSet;
import com.dosh.ecommerce.reviewservice.client.CatalogClient;
import com.dosh.ecommerce.reviewservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.reviewservice.client.PurchaseClient;
import com.dosh.ecommerce.reviewservice.dto.ReviewDtos.*;
import com.dosh.ecommerce.reviewservice.entity.ProductRating;
import com.dosh.ecommerce.reviewservice.entity.ProductReview;
import com.dosh.ecommerce.reviewservice.exception.ApiException;
import com.dosh.ecommerce.reviewservice.repository.RatingRepository;
import com.dosh.ecommerce.reviewservice.repository.ReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Ratings and reviews. Only customers who received the product (per payment-service) may write one; each customer
 * has at most one per product and can change or delete it. Admins can hide a review: it is then neither shown nor
 * counted. Every change updates the product's rating here and in the catalog.
 */
@Service
public class ReviewService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final String NOT_RECEIVED = "You can review this once an order with it has been delivered.";
    private static final String UNAVAILABLE = "Reviews are unavailable right now. Try again shortly.";

    private final ReviewRepository reviews;
    private final RatingRepository ratings;
    private final CatalogClient catalog;
    private final PurchaseClient purchases;
    private final RatingSync ratingSync;

    public ReviewService(ReviewRepository reviews, RatingRepository ratings, CatalogClient catalog,
                         PurchaseClient purchases, RatingSync ratingSync) {
        this.reviews = reviews;
        this.ratings = ratings;
        this.catalog = catalog;
        this.purchases = purchases;
        this.ratingSync = ratingSync;
    }

    @Transactional(readOnly = true)
    public ReviewPage forProduct(Long productId, String sort, int page, int size) {
        Sort order = switch (sort == null ? "" : sort) {
            case "highest" -> Sort.by(Sort.Order.desc("rating"), Sort.Order.desc("createdAt"));
            case "lowest" -> Sort.by(Sort.Order.asc("rating"), Sort.Order.desc("createdAt"));
            default -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        };
        Page<ProductReview> result = reviews.findByProductIdAndHiddenFalse(productId,
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE), order));
        return new ReviewPage(summary(productId), result.getContent().stream().map(ReviewService::view).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional(readOnly = true)
    public ReviewEligibility eligibility(Long productId, String username) {
        var existing = reviews.findByProductIdAndUsername(productId, username);
        if (existing.isPresent()) {
            return new ReviewEligibility(true, null, view(existing.get()));
        }
        visibleProduct(productId);
        return switch (purchases.hasReceived(username, productId)) {
            case YES -> new ReviewEligibility(true, null, null);
            case NO -> new ReviewEligibility(false, NOT_RECEIVED, null);
            case UNKNOWN -> new ReviewEligibility(false, UNAVAILABLE, null);
        };
    }

    @Transactional(readOnly = true)
    public List<MyReview> mine(String username, String productIds) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String part : productIds.split(",")) {
            String id = part.strip();
            if (id.isEmpty()) {
                continue;
            }
            if (!id.matches("\\d{1,18}") || ids.size() >= 100) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Give up to 100 product ids, separated by commas.");
            }
            ids.add(Long.valueOf(id));
        }
        if (ids.isEmpty()) {
            return List.of();
        }
        return reviews.findByUsernameAndProductIdIn(username, ids).stream()
                .map(r -> new MyReview(r.getProductId(), r.getRating(), r.isHidden())).toList();
    }

    /** Creates or replaces the customer's review of the product. */
    @Transactional
    public ReviewView save(Long productId, String username, String authorName, ReviewRequest request) {
        CatalogProduct product = visibleProduct(productId);
        ProductReview review = reviews.findByProductIdAndUsername(productId, username).orElse(null);
        if (review == null) {
            switch (purchases.hasReceived(username, productId)) {
                case NO -> throw new ApiException(HttpStatus.FORBIDDEN, NOT_RECEIVED);
                case UNKNOWN -> throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, UNAVAILABLE);
                case YES -> review = new ProductReview(productId, username);
            }
        }
        review.setProductName(product.name());
        review.setAuthorName(authorName == null || authorName.isBlank() ? null
                : authorName.length() > 80 ? authorName.substring(0, 80) : authorName);
        review.setRating(request.rating());
        review.setTitle(clean(request.title()));
        review.setBody(clean(request.body()));
        ProductReview saved = reviews.saveAndFlush(review);
        refreshRating(productId);
        return view(saved);
    }

    @Transactional
    public void deleteMine(Long productId, String username) {
        reviews.findByProductIdAndUsername(productId, username).ifPresent(r -> {
            reviews.delete(r);
            reviews.flush();
            refreshRating(productId);
        });
    }

    /** The catalog deleted the product: its reviews and rating go too. */
    @Transactional
    public void productDeleted(Long productId) {
        reviews.deleteByProduct(productId);
        ratings.deleteById(productId);
    }

    // ---- admin ----

    @Transactional(readOnly = true)
    public PageResponse<AdminReviewView> adminList(String q, Boolean hidden, Integer rating, int page, int size) {
        Specification<ProductReview> spec = (root, cq, cb) -> cb.conjunction();
        String term = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        if (!term.isEmpty()) {
            String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, cq, cb) -> cb.or(
                    cb.like(cb.lower(cb.coalesce(root.get("productName"), "")), like, '\\'),
                    cb.like(cb.lower(root.get("username")), like, '\\'),
                    cb.like(cb.lower(cb.coalesce(root.get("title"), "")), like, '\\'),
                    cb.like(cb.lower(cb.coalesce(root.get("body"), "")), like, '\\')));
        }
        if (hidden != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("hidden"), hidden));
        }
        if (rating != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("rating"), rating));
        }
        Page<ProductReview> result = reviews.findAll(spec, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE), Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        // current names from the catalog; the stored name if the catalog cannot be reached
        Map<Long, CatalogProduct> products;
        try {
            products = catalog.lookup(result.getContent().stream().map(ProductReview::getProductId).distinct().toList());
        } catch (ApiException e) {
            products = Map.of();
        }
        Map<Long, CatalogProduct> current = products;
        return new PageResponse<>(result.getContent().stream().map(r -> new AdminReviewView(r.getId(), r.getProductId(),
                current.containsKey(r.getProductId()) ? current.get(r.getProductId()).name() : r.getProductName(),
                r.getUsername(), r.getAuthorName(), r.getRating(), r.getTitle(), r.getBody(), r.isHidden(),
                r.getCreatedAt())).toList(), result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional
    public void setHidden(Long id, boolean hidden) {
        ProductReview review = reviews.findById(id).orElseThrow(ReviewService::reviewNotFound);
        if (review.isHidden() != hidden) {
            review.setHidden(hidden);
            reviews.flush();
            refreshRating(review.getProductId());
        }
    }

    @Transactional
    public void delete(Long id) {
        ProductReview review = reviews.findById(id).orElseThrow(ReviewService::reviewNotFound);
        reviews.delete(review);
        reviews.flush();
        refreshRating(review.getProductId());
    }

    // ---- helpers ----

    ReviewSummary summary(Long productId) {
        long[] distribution = new long[5];
        long count = 0;
        long sum = 0;
        for (Object[] row : reviews.countByRating(productId)) {
            int stars = ((Number) row[0]).intValue();
            long n = ((Number) row[1]).longValue();
            if (stars >= 1 && stars <= 5) {
                distribution[stars - 1] = n;
                count += n;
                sum += stars * n;
            }
        }
        BigDecimal average = count == 0 ? null
                : BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
        return new ReviewSummary(average, count, distribution);
    }

    private void refreshRating(Long productId) {
        ReviewSummary summary = summary(productId);
        ProductRating rating = ratings.findById(productId).orElseGet(() -> new ProductRating(productId));
        rating.update(summary.average(), (int) summary.count());
        ratings.save(rating);
        ratingSync.sendAfterCommit(productId);
    }

    private CatalogProduct visibleProduct(Long id) {
        CatalogProduct product = catalog.lookup(List.of(id)).get(id);
        if (product == null || !product.active()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Product not found");
        }
        return product;
    }

    private static String clean(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static ReviewView view(ProductReview r) {
        return new ReviewView(r.getId(), r.getAuthorName(), r.getRating(), r.getTitle(), r.getBody(), r.isHidden(),
                r.getCreatedAt(), r.getUpdatedAt());
    }

    private static ApiException reviewNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Review not found");
    }
}
