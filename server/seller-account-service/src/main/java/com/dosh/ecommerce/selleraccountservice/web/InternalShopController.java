package com.dosh.ecommerce.selleraccountservice.web;

import com.dosh.ecommerce.selleraccountservice.dto.ShopDtos.ShopContact;
import com.dosh.ecommerce.selleraccountservice.service.ShopService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** For the other services only (X-Internal-Api-Key, see SecurityConfig): orders ask who runs a shop. */
@RestController
@RequestMapping("/internal/sellers")
public class InternalShopController {

    private final ShopService shops;

    public InternalShopController(ShopService shops) {
        this.shops = shops;
    }

    @GetMapping("/{id}")
    public ShopContact shop(@PathVariable Long id) {
        return shops.contact(id);
    }

    @GetMapping("/by-owner/{username}")
    public ShopContact byOwner(@PathVariable String username) {
        return shops.contactOfOwner(username);
    }
}
