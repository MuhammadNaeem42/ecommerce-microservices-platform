package com.dosh.ecommerce.selleraccountservice.web;

import com.dosh.ecommerce.selleraccountservice.dto.ShopDtos.*;
import com.dosh.ecommerce.selleraccountservice.security.JwtAuthFilter.TokenDetails;
import com.dosh.ecommerce.selleraccountservice.service.ShopService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** Shop pages for everyone, and the signed-in seller's own shop. */
@RestController
public class ShopController {

    private final ShopService shops;

    public ShopController(ShopService shops) {
        this.shops = shops;
    }

    @GetMapping("/shops/{slug}")
    public ShopProfile profile(@PathVariable String slug) {
        return shops.profile(slug);
    }

    @GetMapping("/sellers/me")
    public MyShop mine(Authentication auth) {
        return shops.mine(auth.getName());
    }

    /** Apply to sell, or send a rejected application again. */
    @PostMapping("/sellers/me")
    @ResponseStatus(HttpStatus.CREATED)
    public MyShop apply(@Valid @RequestBody ShopRequest request, Authentication auth) {
        Long userId = auth.getDetails() instanceof TokenDetails d ? d.userId() : null;
        return shops.apply(auth.getName(), userId, request);
    }

    @PutMapping("/sellers/me")
    public MyShop edit(@Valid @RequestBody ShopRequest request, Authentication auth) {
        return shops.edit(auth.getName(), request);
    }
}
