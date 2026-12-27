package com.ujjaval.ecommerce.commondataservice.service;

import com.ujjaval.ecommerce.commondataservice.client.PurchaseClient;
import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.ujjaval.ecommerce.commondataservice.entity.Product;
import com.ujjaval.ecommerce.commondataservice.entity.Review;
import com.ujjaval.ecommerce.commondataservice.exception.ApiException;
import com.ujjaval.ecommerce.commondataservice.repository.ProductRepository;
import com.ujjaval.ecommerce.commondataservice.repository.ReviewRepository;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Ratings and reviews. Only customers who received the product (per payment-service) may write one; each customer
 * has at most one per product and can change or delete it. Admins can hide a review: it is then neither shown nor
 * counted. The product keeps a copy of the visible average and count for cards and sorting.
 */
@Service
public class ReviewService {

    private static final int MAX_PAGE_SIZE = 50;

    private final ReviewRepository reviews;
    private final ProductRepository products;
    private final PurchaseClient purchases;
    private final CatalogCache cache;

    public ReviewService(ReviewRepository reviews, ProductRepository products, PurchaseClient purchases,
                         CatalogCache cache) {
        this.reviews = reviews;
        this.products = products;
        this.purchases = purchases;
        this.cache = cache;
    }

    @Transactional(readOnly = true)
    public ReviewPage forProduct(Long productId, String sort, int page, int size) {
        Product product = visibleProduct(productId);
        Sort order = switch (sort == null ? "" : sort) {
            case "highest" -> Sort.by(Sort.Order.desc("rating"), Sort.Order.desc("createdAt"));
            case "lowest" -> Sort.by(Sort.Order.asc("rating"), Sort.Order.desc("createdAt"));
            default -> Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        };
        Page<Review> result = reviews.findByProductIdAndHiddenFalse(product.getId(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE), order));
        return new ReviewPage(summary(product.getId()), result.getContent().stream().map(ReviewService::view).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional(readOnly = true)
    public ReviewEligibility eligibility(Long productId, String username) {
        Product product = visibleProduct(productId);
        var existing = reviews.findByProductIdAndUsername(product.getId(), username);
        if (existing.isPresent()) {
            return new ReviewEligibility(true, null, view(existing.get()));
        }
        return switch (purchases.hasReceived(username, product.getId())) {
            case YES -> new ReviewEligibility(true, null, null);
            case NO -> new ReviewEligibility(false, "You can review this once an order with it has been delivered.", null);
            case UNKNOWN -> new ReviewEligibility(false, "Reviews are unavailable right now. Try again shortly.", null);
        };
    }

    /** Creates or replaces the customer's review of the product. */
    @Transactional
    public ReviewView save(Long productId, String username, String authorName, ReviewRequest request) {
        Product product = visibleProduct(productId);
        Review review = reviews.findByProductIdAndUsername(product.getId(), username).orElse(null);
        if (review == null) {
            switch (purchases.hasReceived(username, product.getId())) {
                case NO -> throw new ApiException(HttpStatus.FORBIDDEN,
                        "You can review this once an order with it has been delivered.");
                case UNKNOWN -> throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Reviews are unavailable right now. Try again shortly.");
                case YES -> review = new Review(product, username);
            }
        }
        review.setAuthorName(authorName == null || authorName.isBlank() ? null
                : authorName.length() > 80 ? authorName.substring(0, 80) : authorName);
        review.setRating(request.rating());
        review.setTitle(clean(request.title()));
        review.setBody(clean(request.body()));
        Review saved = reviews.saveAndFlush(review);
        refreshRating(product);
        return view(saved);
    }

    @Transactional
    public void deleteMine(Long productId, String username) {
        reviews.findByProductIdAndUsername(productId, username).ifPresent(r -> {
            reviews.delete(r);
            reviews.flush();
            refreshRating(r.getProduct());
        });
    }

    // ---- admin ----

    @Transactional(readOnly = true)
    public PageResponse<AdminReviewView> adminList(String q, Boolean hidden, Integer rating, int page, int size) {
        Specification<Review> spec = (root, cq, cb) -> cb.conjunction();
        String term = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        if (!term.isEmpty()) {
            String like = "%" + term.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, cq, cb) -> {
                Join<Review, Product> product = root.join("product", JoinType.INNER);
                return cb.or(cb.like(cb.lower(product.get("name")), like, '\\'),
                        cb.like(cb.lower(root.get("username")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("title"), "")), like, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.get("body"), "")), like, '\\'));
            });
        }
        if (hidden != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("hidden"), hidden));
        }
        if (rating != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("rating"), rating));
        }
        Page<Review> result = reviews.findAll(spec, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE), Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new PageResponse<>(result.getContent().stream().map(r -> new AdminReviewView(r.getId(),
                r.getProduct().getId(), r.getProduct().getName(), r.getUsername(), r.getAuthorName(), r.getRating(),
                r.getTitle(),
                r.getBody(), r.isHidden(), r.getCreatedAt())).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional
    public void setHidden(Long id, boolean hidden) {
        Review review = reviews.findById(id).orElseThrow(ReviewService::reviewNotFound);
        if (review.isHidden() != hidden) {
            review.setHidden(hidden);
            reviews.flush();
            refreshRating(review.getProduct());
        }
    }

    @Transactional
    public void delete(Long id) {
        Review review = reviews.findById(id).orElseThrow(ReviewService::reviewNotFound);
        reviews.delete(review);
        reviews.flush();
        refreshRating(review.getProduct());
    }

    // ---- helpers ----

    private ReviewSummary summary(Long productId) {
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

    private void refreshRating(Product product) {
        ReviewSummary summary = summary(product.getId());
        product.setRating(summary.average(), (int) summary.count());
        products.save(product);
        cache.invalidate();
    }

    private Product visibleProduct(Long id) {
        return products.findById(id).filter(Product::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Product not found"));
    }

    private static String clean(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static ReviewView view(Review r) {
        return new ReviewView(r.getId(), r.getAuthorName(), r.getRating(), r.getTitle(), r.getBody(), r.isHidden(),
                r.getCreatedAt(), r.getUpdatedAt());
    }

    private static ApiException reviewNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Review not found");
    }
}
