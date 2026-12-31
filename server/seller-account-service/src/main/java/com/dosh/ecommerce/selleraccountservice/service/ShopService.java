package com.dosh.ecommerce.selleraccountservice.service;

import com.dosh.ecommerce.selleraccountservice.dto.ShopDtos.*;
import com.dosh.ecommerce.selleraccountservice.entity.DocumentKind;
import com.dosh.ecommerce.selleraccountservice.entity.Shop;
import com.dosh.ecommerce.selleraccountservice.entity.ShopDocument;
import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import com.dosh.ecommerce.selleraccountservice.entity.VerificationStatus;
import com.dosh.ecommerce.selleraccountservice.exception.ApiException;
import com.dosh.ecommerce.selleraccountservice.repository.ShopDocumentRepository;
import com.dosh.ecommerce.selleraccountservice.repository.ShopRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shops on the marketplace. Anyone signed in can apply (one shop per account); an admin approves or rejects the
 * application, and can suspend an open shop (its products are hidden) and reinstate it. A rejected seller can change
 * the application and send it again.
 */
@Service
public class ShopService {

    private static final Logger log = LoggerFactory.getLogger(ShopService.class);
    static final int MAX_DOCUMENTS = 6;

    /** A document as stored, to send back to its owner or an admin. */
    public record DocumentFile(String name, String contentType, byte[] bytes) {
    }

    private final ShopRepository shops;
    private final ShopDocumentRepository documents;
    private final DocumentStorage storage;
    private final ZoneId zone;

    public ShopService(ShopRepository shops, ShopDocumentRepository documents, DocumentStorage storage,
                       @Value("${sellers.time-zone:UTC}") String timeZone) {
        this.documents = documents;
        this.storage = storage;
        this.zone = ZoneId.of(timeZone);
        this.shops = shops;
    }

    // ---- the seller ----

    @Transactional(readOnly = true)
    public MyShop mine(String username) {
        return mine(owned(username));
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

    // ---- the shop's page, holidays and verification (the seller) ----

    @Transactional
    public MyShop saveProfile(String username, ProfileRequest r) {
        Shop shop = owned(username);
        if (shop.getStatus() == ShopStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Send your application again first.");
        }
        shop.profile(r.logoUrl(), r.bannerUrl(), r.shippingPolicy(), r.returnPolicy());
        return mine(shop);
    }

    /** Hides the shop's products until the seller is back (they can still change them meanwhile). */
    @Transactional
    public MyShop startHoliday(String username, HolidayRequest r) {
        Shop shop = owned(username);
        if (shop.getStatus() != ShopStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, "Only an open shop can go on holiday.");
        }
        LocalDate today = LocalDate.now(zone);
        if (r.backOn() != null && (!r.backOn().isAfter(today) || r.backOn().isAfter(today.plusYears(1)))) {
            String message = "Choose a day after today, within a year.";
            throw new ApiException(HttpStatus.BAD_REQUEST, message, Map.of("backOn", message));
        }
        boolean starting = !shop.isOnHoliday();
        shop.startHoliday(r.backOn(), r.message());
        if (starting) {
            log.info("Shop {} is on holiday until {}", shop.getId(), r.backOn() == null ? "further notice" : r.backOn());
        }
        return mine(shop);
    }

    @Transactional
    public MyShop endHoliday(String username) {
        Shop shop = owned(username);
        if (shop.isOnHoliday()) {
            shop.endHoliday();
            log.info("Shop {} is back from holiday", shop.getId());
        }
        return mine(shop);
    }

    /** Holidays that reached their last day: the shops open again. */
    @Transactional
    public int endFinishedHolidays() {
        List<Shop> over = shops.findByOnHolidayTrueAndHolidayBackOnLessThanEqual(LocalDate.now(zone));
        over.forEach(Shop::endHoliday);
        if (!over.isEmpty()) {
            log.info("{} shop(s) back from holiday", over.size());
        }
        return over.size();
    }

    @Transactional
    public DocumentView addDocument(String username, DocumentKind kind, String originalName, byte[] bytes) {
        Shop shop = owned(username);
        checkDocumentsOpen(shop);
        if (documents.countByShopId(shop.getId()) >= MAX_DOCUMENTS) {
            throw new ApiException(HttpStatus.CONFLICT, "You can send at most " + MAX_DOCUMENTS + " documents. Remove one first.");
        }
        DocumentStorage.Stored stored = storage.store(shop.getId(), bytes);
        ShopDocument doc = documents.save(new ShopDocument(shop, kind, cleanName(originalName), stored.contentType(),
                stored.size(), stored.name(), stored.sha256(), username));
        log.info("Shop {} added a {} document ({} bytes)", shop.getId(), kind, stored.size());
        return view(doc);
    }

    @Transactional
    public void deleteDocument(String username, Long documentId) {
        Shop shop = owned(username);
        checkDocumentsOpen(shop);
        ShopDocument doc = documents.findByIdAndShopId(documentId, shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Document not found."));
        documents.delete(doc);
        storage.delete(doc.getStoredName());
    }

    @Transactional(readOnly = true)
    public DocumentFile myDocumentFile(String username, Long documentId) {
        return file(owned(username).getId(), documentId);
    }

    /** Sends the documents to the store for checking. An identity document is needed. */
    @Transactional
    public MyShop submitVerification(String username) {
        Shop shop = owned(username);
        checkDocumentsOpen(shop);
        if (!documents.existsByShopIdAndKind(shop.getId(), DocumentKind.IDENTITY)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Add an identity document (ID card or passport) first.");
        }
        shop.submitVerification();
        log.info("Shop {} sent its documents for checking", shop.getId());
        return mine(shop);
    }

    // ---- shoppers ----

    @Transactional(readOnly = true)
    public ShopProfile profile(String slug) {
        Shop shop = shops.findBySlug(slug).filter(s -> s.getStatus() == ShopStatus.APPROVED)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "This shop doesn't exist or is closed."));
        return new ShopProfile(shop.getId(), shop.getName(), shop.getSlug(), shop.getDescription(),
                shop.getDecidedAt() != null ? shop.getDecidedAt() : shop.getCreatedAt(), shop.getLogoUrl(),
                shop.getBannerUrl(), shop.getShippingPolicy(), shop.getReturnPolicy(), shop.isVerified(),
                shop.isOnHoliday(), shop.getHolidayBackOn(), shop.getHolidayMessage());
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
                s.getOwnerUsername(), s.getContactEmail(), s.getStatus(), s.getCreatedAt(), s.getDecidedAt(), s.getVerification())).toList(),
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
                shop.getContactEmail(), shop.isVerified());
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

    @Transactional
    public AdminShop verify(Long id, String admin) {
        Shop shop = find(id);
        if (shop.getVerification() != VerificationStatus.SUBMITTED) {
            throw new ApiException(HttpStatus.CONFLICT, "There are no documents waiting to be checked.");
        }
        shop.decideVerification(VerificationStatus.VERIFIED, null, admin);
        log.info("Shop {} verified by {}", id, admin);
        return admin(shop);
    }

    @Transactional
    public AdminShop rejectVerification(Long id, String reason, String admin) {
        Shop shop = find(id);
        if (shop.getVerification() != VerificationStatus.SUBMITTED) {
            throw new ApiException(HttpStatus.CONFLICT, "There are no documents waiting to be checked.");
        }
        shop.decideVerification(VerificationStatus.REJECTED, required(reason, "Tell the seller what is wrong with the documents."), admin);
        return admin(shop);
    }

    @Transactional(readOnly = true)
    public DocumentFile adminDocumentFile(Long shopId, Long documentId) {
        find(shopId);
        return file(shopId, documentId);
    }

    // ---- helpers ----

    private Shop owned(String username) {
        return shops.findByOwnerUsername(username)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "You haven't applied to sell yet."));
    }

    /** Documents can change until they are sent for checking, and again if the store refused them. */
    private static void checkDocumentsOpen(Shop shop) {
        if (shop.getStatus() == ShopStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Send your application again first.");
        }
        switch (shop.getVerification()) {
            case SUBMITTED -> throw new ApiException(HttpStatus.CONFLICT, "Your documents are being checked by the store.");
            case VERIFIED -> throw new ApiException(HttpStatus.CONFLICT,
                    "Your shop is verified. Ask the store if its documents need to change.");
            default -> {
            }
        }
    }

    private DocumentFile file(Long shopId, Long documentId) {
        ShopDocument doc = documents.findByIdAndShopId(documentId, shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Document not found."));
        return new DocumentFile(doc.getOriginalName(), doc.getContentType(), storage.read(doc.getStoredName()));
    }

    /** The sent file's name, kept only for showing: no folders, no control characters, at most 200 characters. */
    static String cleanName(String name) {
        String base = name == null ? "" : name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (base.isEmpty()) {
            base = "document";
        }
        return base.length() > 200 ? base.substring(base.length() - 200) : base;
    }

    private VerificationView verification(Shop s) {
        return new VerificationView(s.getVerification(), s.getVerificationNote(), s.getVerificationDecidedAt(),
                documents.findByShopIdOrderByUploadedAtAscIdAsc(s.getId()).stream().map(ShopService::view).toList());
    }

    private static DocumentView view(ShopDocument d) {
        return new DocumentView(d.getId(), d.getKind(), d.getOriginalName(), d.getContentType(), d.getSizeBytes(), d.getUploadedAt());
    }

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

    private MyShop mine(Shop s) {
        return new MyShop(s.getId(), s.getName(), s.getSlug(), s.getDescription(), s.getContactEmail(), s.getStatus(),
                s.getStatusNote(), s.getCreatedAt(), s.getDecidedAt(), s.getLogoUrl(), s.getBannerUrl(),
                s.getShippingPolicy(), s.getReturnPolicy(), s.isOnHoliday(), s.getHolidayBackOn(), s.getHolidayMessage(),
                verification(s));
    }

    private AdminShop admin(Shop s) {
        return new AdminShop(s.getId(), s.getName(), s.getSlug(), s.getDescription(), s.getOwnerUsername(), s.getOwnerUserId(),
                s.getContactEmail(), s.getStatus(), s.getStatusNote(), s.getCreatedAt(), s.getUpdatedAt(), s.getDecidedAt(),
                s.getDecidedBy(), !s.needsSync(), s.getLogoUrl(), s.getBannerUrl(), s.getShippingPolicy(),
                s.getReturnPolicy(), s.isOnHoliday(), s.getHolidayBackOn(), s.getHolidayMessage(), verification(s),
                s.getVerificationDecidedBy());
    }
}
