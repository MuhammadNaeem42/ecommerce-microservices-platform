package com.dosh.ecommerce.reviewservice.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class ReviewDtos {

    private ReviewDtos() {
    }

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

    /** One of the customer's own reviews, for their orders page. hidden: taken down by the store. */
    public record MyReview(Long productId, int rating, boolean hidden) {
    }

    public record ReviewVisibilityRequest(@NotNull Boolean hidden) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }
}
