package com.ujjaval.ecommerce.commondataservice.web;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.ujjaval.ecommerce.commondataservice.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Product reviews: anyone can read them; customers who received the product can write one. */
@RestController
@RequestMapping("/products/{productId}/reviews")
public class ReviewController {

    private final ReviewService reviews;

    public ReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    public ReviewPage list(@PathVariable Long productId, @RequestParam(defaultValue = "newest") String sort,
                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return reviews.forProduct(productId, sort, page, size);
    }

    /** Whether the signed-in customer may review the product, and their review if they wrote one. */
    @GetMapping("/mine")
    public ReviewEligibility mine(@PathVariable Long productId, Authentication auth) {
        return reviews.eligibility(productId, auth.getName());
    }

    @PutMapping("/mine")
    public ReviewView save(@PathVariable Long productId, @Valid @RequestBody ReviewRequest request,
                           Authentication auth) {
        String displayName = auth.getDetails() instanceof String s ? s : null;
        return reviews.save(productId, auth.getName(), displayName, request);
    }

    @DeleteMapping("/mine")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long productId, Authentication auth) {
        reviews.deleteMine(productId, auth.getName());
    }
}
