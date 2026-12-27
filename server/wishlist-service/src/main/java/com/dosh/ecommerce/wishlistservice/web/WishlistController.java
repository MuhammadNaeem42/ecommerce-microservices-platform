package com.dosh.ecommerce.wishlistservice.web;

import com.dosh.ecommerce.wishlistservice.dto.ProductCard;
import com.dosh.ecommerce.wishlistservice.service.WishlistService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The signed-in customer's saved products. */
@RestController
public class WishlistController {

    private final WishlistService wishlist;

    public WishlistController(WishlistService wishlist) {
        this.wishlist = wishlist;
    }

    @GetMapping("/items")
    public List<ProductCard> list(Authentication auth) {
        return wishlist.list(auth.getName());
    }

    @PutMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable Long productId, Authentication auth) {
        wishlist.add(auth.getName(), productId);
    }

    @DeleteMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long productId, Authentication auth) {
        wishlist.remove(auth.getName(), productId);
    }

    /** Called by the catalog service when a product is deleted. */
    @DeleteMapping("/internal/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void productDeleted(@PathVariable Long productId) {
        wishlist.productDeleted(productId);
    }
}
