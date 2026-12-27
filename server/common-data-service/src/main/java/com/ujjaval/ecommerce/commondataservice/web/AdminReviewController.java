package com.ujjaval.ecommerce.commondataservice.web;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.ujjaval.ecommerce.commondataservice.service.ReviewService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** Review moderation. */
@RestController
@RequestMapping("/admin/reviews")
public class AdminReviewController {

    private final ReviewService reviews;

    public AdminReviewController(ReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    public PageResponse<AdminReviewView> list(@RequestParam(defaultValue = "") String q,
                                              @RequestParam(required = false) Boolean hidden,
                                              @RequestParam(required = false) Integer rating,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return reviews.adminList(q, hidden, rating, page, size);
    }

    @PatchMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setHidden(@PathVariable Long id, @Valid @RequestBody ReviewVisibilityRequest request) {
        reviews.setHidden(id, request.hidden());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        reviews.delete(id);
    }
}
