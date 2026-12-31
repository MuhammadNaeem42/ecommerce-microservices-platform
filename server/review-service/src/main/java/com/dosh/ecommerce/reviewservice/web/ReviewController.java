package com.dosh.ecommerce.reviewservice.web;

import java.util.List;

import com.dosh.ecommerce.reviewservice.dto.ReviewDtos.*;
import com.dosh.ecommerce.reviewservice.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Anyone can read reviews; customers who received a product can write one; admins moderate them. */
@RestController
public class ReviewController {

    private final ReviewService reviews;

    public ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping("/products/{productId}/reviews")
    public ReviewPage list(@PathVariable Long productId, @RequestParam(defaultValue = "newest") String sort,
                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return reviews.forProduct(productId, sort, page, size);
    }

    /** Whether the signed-in customer may review the product, and their review if they wrote one. */
    /** The signed-in customer's reviews of these products (comma-separated ids), for "Write a review" on their orders. */
    @GetMapping("/reviews/mine")
    public List<MyReview> mineOf(@RequestParam String productIds, Authentication auth) {
        return reviews.mine(auth.getName(), productIds);
    }

    @GetMapping("/products/{productId}/reviews/mine")
    public ReviewEligibility mine(@PathVariable Long productId, Authentication auth) {
        return reviews.eligibility(productId, auth.getName());
    }

    @PutMapping("/products/{productId}/reviews/mine")
    public ReviewView save(@PathVariable Long productId, @Valid @RequestBody ReviewRequest request,
                           Authentication auth) {
        String displayName = auth.getDetails() instanceof String s ? s : null;
        return reviews.save(productId, auth.getName(), displayName, request);
    }

    @DeleteMapping("/products/{productId}/reviews/mine")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteMine(@PathVariable Long productId, Authentication auth) {
        reviews.deleteMine(productId, auth.getName());
    }

    // ---- administration ----

    @GetMapping("/admin/reviews")
    public PageResponse<AdminReviewView> adminList(@RequestParam(defaultValue = "") String q,
                                                   @RequestParam(required = false) Boolean hidden,
                                                   @RequestParam(required = false) Integer rating,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return reviews.adminList(q, hidden, rating, page, size);
    }

    @PatchMapping("/admin/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setHidden(@PathVariable Long id, @Valid @RequestBody ReviewVisibilityRequest request) {
        reviews.setHidden(id, request.hidden());
    }

    @DeleteMapping("/admin/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        reviews.delete(id);
    }

    /** Called by the catalog service when a product is deleted. */
    @DeleteMapping("/internal/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void productDeleted(@PathVariable Long productId) {
        reviews.productDeleted(productId);
    }
}
