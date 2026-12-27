package com.dosh.ecommerce.wishlistservice.service;

import com.dosh.ecommerce.wishlistservice.client.CatalogClient;
import com.dosh.ecommerce.wishlistservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.wishlistservice.dto.ProductCard;
import com.dosh.ecommerce.wishlistservice.entity.WishlistItem;
import com.dosh.ecommerce.wishlistservice.exception.ApiException;
import com.dosh.ecommerce.wishlistservice.repository.WishlistRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Saved products. This service stores only which customer saved which product id; names, prices and stock
 * come from the catalog when the list is shown, so they are always current. Hidden products are left out
 * (and come back when shown again); deleted products are removed when the catalog reports the deletion.
 */
@Service
public class WishlistService {

    public static final int MAX_ITEMS = 200;

    private final WishlistRepository wishlist;
    private final CatalogClient catalog;

    public WishlistService(WishlistRepository wishlist, CatalogClient catalog) {
        this.wishlist = wishlist;
        this.catalog = catalog;
    }

    @Transactional(readOnly = true)
    public List<ProductCard> list(String username) {
        List<WishlistItem> items = wishlist.findByUsernameOrderByCreatedAtDescIdDesc(username);
        Map<Long, CatalogProduct> products = catalog.lookup(items.stream().map(WishlistItem::getProductId).toList());
        return items.stream()
                .map(i -> products.get(i.getProductId()))
                .filter(p -> p != null && p.active())
                .map(p -> new ProductCard(p.id(), p.name(), p.price(), p.imageUrl(), p.brand(), p.stock(), p.stock() > 0,
                        p.rating(), p.reviewCount()))
                .toList();
    }

    /** Saves the product; saving it twice is harmless. */
    @Transactional
    public void add(String username, Long productId) {
        if (wishlist.findByUsernameAndProductId(username, productId).isPresent()) {
            return;
        }
        CatalogProduct product = catalog.lookup(List.of(productId)).get(productId);
        if (product == null || !product.active()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Product not found");
        }
        if (wishlist.countByUsername(username) >= MAX_ITEMS) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Your saved list is full (" + MAX_ITEMS + " items). Remove something to save this.");
        }
        // a save from another tab at the same moment hits the unique key: GlobalExceptionHandler answers 409
        wishlist.save(new WishlistItem(username, productId));
    }

    @Transactional
    public void remove(String username, Long productId) {
        wishlist.findByUsernameAndProductId(username, productId).ifPresent(wishlist::delete);
    }

    /** The catalog deleted the product: take it off every list. */
    @Transactional
    public int productDeleted(Long productId) {
        return wishlist.deleteByProduct(productId);
    }
}
