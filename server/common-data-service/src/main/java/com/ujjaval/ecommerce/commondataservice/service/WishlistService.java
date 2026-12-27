package com.ujjaval.ecommerce.commondataservice.service;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.ProductCard;
import com.ujjaval.ecommerce.commondataservice.entity.Product;
import com.ujjaval.ecommerce.commondataservice.entity.WishlistItem;
import com.ujjaval.ecommerce.commondataservice.exception.ApiException;
import com.ujjaval.ecommerce.commondataservice.repository.ProductRepository;
import com.ujjaval.ecommerce.commondataservice.repository.WishlistRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Products a signed-in customer saved for later. Hidden products drop out of the list until shown again. */
@Service
public class WishlistService {

    public static final int MAX_ITEMS = 200;

    private final WishlistRepository wishlist;
    private final ProductRepository products;

    public WishlistService(WishlistRepository wishlist, ProductRepository products) {
        this.wishlist = wishlist;
        this.products = products;
    }

    @Transactional(readOnly = true)
    public List<ProductCard> list(String username) {
        return wishlist.findVisible(username).stream().map(w -> CatalogQueryService.card(w.getProduct())).toList();
    }

    /** Saves the product; saving it twice is harmless. */
    @Transactional
    public void add(String username, Long productId) {
        if (wishlist.findByUsernameAndProductId(username, productId).isPresent()) {
            return;
        }
        Product product = products.findById(productId).filter(Product::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Product not found"));
        if (wishlist.countByUsername(username) >= MAX_ITEMS) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Your saved list is full (" + MAX_ITEMS + " items). Remove something to save this.");
        }
        // a save from another tab at the same moment hits the unique key: GlobalExceptionHandler answers 409
        wishlist.save(new WishlistItem(username, product));
    }

    @Transactional
    public void remove(String username, Long productId) {
        wishlist.findByUsernameAndProductId(username, productId).ifPresent(wishlist::delete);
    }
}
