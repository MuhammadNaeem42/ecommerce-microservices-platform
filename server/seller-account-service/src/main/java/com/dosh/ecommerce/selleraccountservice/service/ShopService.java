package com.dosh.ecommerce.selleraccountservice.service;

import com.dosh.ecommerce.selleraccountservice.dto.ShopDtos.*;
import com.dosh.ecommerce.selleraccountservice.entity.Shop;
import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import com.dosh.ecommerce.selleraccountservice.exception.ApiException;
import com.dosh.ecommerce.selleraccountservice.repository.ShopRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;

/**
 * Shops on the marketplace. Anyone signed in can apply (one shop per account); an admin approves or rejects the
 * application, and can suspend an open shop (its products are hidden) and reinstate it. A rejected seller can change
 * the application and send it again.
 */
@Service
public class ShopService {

    private final ShopRepository shops;

    public ShopService(ShopRepository shops) {
        this.shops = shops;
    }

    // ---- the seller ----

    @Transactional(readOnly = true)
    public MyShop mine(String username) {
        return mine(shops.findByOwnerUsername(username).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "You haven't applied to sell yet.")));
    }

    @Transactional
    public MyShop apply(String username, Long userId, ShopRequest request) {
        Shop shop = shops.findByOwnerUsername(username).orElse(null);
        if (shop != null && shop.getStatus() != ShopStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, shop.getStatus() == ShopStatus.PENDING
                    ? "Your application is already waiting for the store." : "You already have a shop.");
        }
        checkNameFree(request.name(), shop == null ? null : shop.getId());
        if (shop == null) {
            shop = new Shop(username, userId, freeSlug(request.name()));
        }
        shop.apply(request.name(), request.description(), request.contactEmail());
        return mine(shops.save(shop));
    }

    @Transactional
    public MyShop edit(String username, ShopRequest request) {
        Shop shop = shops.findByOwnerUsername(username).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "You haven't applied to sell yet."));
        if (shop.getStatus() == ShopStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Send your application again to change it.");
        }
        checkNameFree(request.name(), shop.getId());
        shop.edit(request.name(), request.description(), request.contactEmail());
        return mine(shop);
    }

    // ---- shoppers ----

    @Transactional(readOnly = true)
    public ShopProfile profile(String slug) {
        Shop shop = shops.findBySlug(slug).filter(s -> s.getStatus() == ShopStatus.APPROVED)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "This shop doesn't exist or is closed."));
        return new ShopProfile(shop.getId(), shop.getName(), shop.getSlug(), shop.getDescription(),
                shop.getDecidedAt() != null ? shop.getDecidedAt() : shop.getCreatedAt());
    }

    // ---- the store's admins ----

    @Transactional(readOnly = true)
    public PageResponse<AdminShopRow> list(ShopStatus status, String q, int page, int size) {
        Specification<Shop> spec = (root, cq, cb) -> cb.conjunction();
        if (status != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("status"), status));
        }
        if (q != null && !q.isBlank()) {
            String like = "%" + q.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            spec = spec.and((root, cq, cb) -> cb.or(cb.like(cb.lower(root.get("name")), like, '\\'),
                    cb.like(cb.lower(root.get("ownerUsername")), like, '\\'),
                    cb.like(cb.lower(root.get("contactEmail")), like, '\\')));
        }
        // waiting applications first in time order, the rest newest first
        Sort sort = status == ShopStatus.PENDING ? Sort.by("createdAt", "id") : Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));
        Page<Shop> result = shops.findAll(spec, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), sort));
        return new PageResponse<>(result.getContent().stream().map(s -> new AdminShopRow(s.getId(), s.getName(), s.getSlug(),
                s.getOwnerUsername(), s.getContactEmail(), s.getStatus(), s.getCreatedAt(), s.getDecidedAt())).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional(readOnly = true)
    public ShopCounts counts() {
        return new ShopCounts(shops.countByStatus(ShopStatus.PENDING), shops.countByStatus(ShopStatus.APPROVED),
                shops.countByStatus(ShopStatus.REJECTED), shops.countByStatus(ShopStatus.SUSPENDED));
    }

    @Transactional(readOnly = true)
    public ShopContact contact(Long id) {
        return contact(shops.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop not found.")));
    }

    @Transactional(readOnly = true)
    public ShopContact contactOfOwner(String username) {
        return contact(shops.findByOwnerUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop not found.")));
    }

    private static ShopContact contact(Shop shop) {
        return new ShopContact(shop.getId(), shop.getName(), shop.getSlug(), shop.getStatus(), shop.getOwnerUsername(),
                shop.getContactEmail());
    }

    @Transactional(readOnly = true)
    public AdminShop get(Long id) {
        return admin(find(id));
    }

    @Transactional
    public AdminShop approve(Long id, String admin) {
        Shop shop = find(id);
        switch (shop.getStatus()) {
            case PENDING -> shop.decide(ShopStatus.APPROVED, "APPROVED", null, admin);
            case SUSPENDED -> throw new ApiException(HttpStatus.CONFLICT, "This shop is suspended: reinstate it instead.");
            default -> throw new ApiException(HttpStatus.CONFLICT, "Only waiting applications can be approved.");
        }
        return admin(shop);
    }

    @Transactional
    public AdminShop reject(Long id, String reason, String admin) {
        Shop shop = find(id);
        if (shop.getStatus() != ShopStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "Only waiting applications can be rejected.");
        }
        shop.decide(ShopStatus.REJECTED, "REJECTED", required(reason, "Tell the seller why, so they can fix it."), admin);
        return admin(shop);
    }

    @Transactional
    public AdminShop suspend(Long id, String reason, String admin) {
        Shop shop = find(id);
        if (shop.getStatus() != ShopStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, "Only open shops can be suspended.");
        }
        shop.decide(ShopStatus.SUSPENDED, "SUSPENDED", required(reason, "Tell the seller why their shop is paused."), admin);
        return admin(shop);
    }

    @Transactional
    public AdminShop reinstate(Long id, String admin) {
        Shop shop = find(id);
        if (shop.getStatus() != ShopStatus.SUSPENDED) {
            throw new ApiException(HttpStatus.CONFLICT, "Only suspended shops can be reinstated.");
        }
        shop.decide(ShopStatus.APPROVED, "REINSTATED", null, admin);
        return admin(shop);
    }

    // ---- helpers ----

    private Shop find(Long id) {
        return shops.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop not found."));
    }

    private void checkNameFree(String name, Long id) {
        boolean taken = id == null ? shops.existsByNameIgnoreCase(name) : shops.existsByNameIgnoreCaseAndIdNot(name, id);
        if (taken) {
            String message = "Another shop already has this name.";
            throw new ApiException(HttpStatus.CONFLICT, message, Map.of("name", message));
        }
    }

    private static String required(String reason, String message) {
        if (reason == null || reason.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message, Map.of("reason", message));
        }
        return reason.strip();
    }

    /** "Café Noir & Co." → "cafe-noir-co"; "-2", "-3"… if taken. */
    String freeSlug(String name) {
        String base = slug(name);
        String slug = base;
        for (int n = 2; shops.existsBySlug(slug); n++) {
            slug = base + "-" + n;
        }
        return slug;
    }

    static String slug(String name) {
        String ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String slug = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (slug.length() > 60) {
            slug = slug.substring(0, 60).replaceAll("-+$", "");
        }
        return slug.isEmpty() ? "shop" : slug;
    }

    private static MyShop mine(Shop s) {
        return new MyShop(s.getId(), s.getName(), s.getSlug(), s.getDescription(), s.getContactEmail(), s.getStatus(),
                s.getStatusNote(), s.getCreatedAt(), s.getDecidedAt());
    }

    private static AdminShop admin(Shop s) {
        return new AdminShop(s.getId(), s.getName(), s.getSlug(), s.getDescription(), s.getOwnerUsername(), s.getOwnerUserId(),
                s.getContactEmail(), s.getStatus(), s.getStatusNote(), s.getCreatedAt(), s.getUpdatedAt(), s.getDecidedAt(),
                s.getDecidedBy(), !s.needsSync());
    }
}
