package com.ujjaval.ecommerce.commondataservice.web;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.ProductCard;
import com.ujjaval.ecommerce.commondataservice.service.WishlistService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The signed-in customer's saved products. */
@RestController
@RequestMapping("/wishlist")
public class WishlistController {

    private final WishlistService wishlist;

    public WishlistController(WishlistService wishlist) {
        this.wishlist = wishlist;
    }

    @GetMapping
    public List<ProductCard> list(Authentication auth) {
        return wishlist.list(auth.getName());
    }

    @PutMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@PathVariable Long productId, Authentication auth) {
        wishlist.add(auth.getName(), productId);
    }

    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long productId, Authentication auth) {
        wishlist.remove(auth.getName(), productId);
    }
}
