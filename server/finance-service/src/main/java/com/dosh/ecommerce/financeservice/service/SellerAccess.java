package com.dosh.ecommerce.financeservice.service;

import com.dosh.ecommerce.financeservice.client.SellerClient;
import com.dosh.ecommerce.financeservice.client.SellerClient.Shop;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/** The shop of the signed-in seller: approved or suspended (a suspended shop still sees what it is owed). */
@Component
public class SellerAccess {

    private final SellerClient sellers;

    public SellerAccess(SellerClient sellers) {
        this.sellers = sellers;
    }

    public Shop current(Authentication auth) {
        Shop shop = sellers.byOwner(auth.getName())
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "You don't have a shop yet."));
        if (!shop.hasAccount()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Your shop isn't open yet.");
        }
        return shop;
    }
}
