package com.dosh.ecommerce.selleraccountservice.service;

import com.dosh.ecommerce.selleraccountservice.client.CatalogClient;
import com.dosh.ecommerce.selleraccountservice.client.CatalogClient.SellerUpdate;
import com.dosh.ecommerce.selleraccountservice.client.NotificationClient;
import com.dosh.ecommerce.selleraccountservice.client.NotificationClient.SellerEmail;
import com.dosh.ecommerce.selleraccountservice.entity.Shop;
import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import com.dosh.ecommerce.selleraccountservice.entity.VerificationStatus;
import com.dosh.ecommerce.selleraccountservice.repository.ShopRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/**
 * Sends what shops' changes call for: the catalog's copy of the shop (so its products are shown or hidden), the email
 * to the seller, and the email to the store's admins about a new application. Each is retried until it gets through;
 * a newer change replaces an older one not yet sent.
 */
@Service
public class ShopOutbox {

    private static final Logger log = LoggerFactory.getLogger(ShopOutbox.class);

    private final ShopRepository shops;
    private final CatalogClient catalog;
    private final NotificationClient notifications;
    private final List<String> adminEmails;

    public ShopOutbox(ShopRepository shops, CatalogClient catalog, NotificationClient notifications,
                      @Value("${sellers.admin-emails:}") String adminEmails) {
        this.shops = shops;
        this.catalog = catalog;
        this.notifications = notifications;
        this.adminEmails = Arrays.stream((adminEmails == null ? "" : adminEmails).split("[,;\\s]+"))
                .map(e -> e.trim().toLowerCase(Locale.ROOT)).filter(e -> e.matches("[^@\\s]+@[^@\\s]+")).distinct().toList();
    }

    @Scheduled(fixedDelayString = "${sellers.outbox-interval-ms:10000}", initialDelayString = "${sellers.outbox-initial-delay-ms:15000}")
    public void scheduled() {
        try {
            send();
        } catch (RuntimeException e) {
            log.warn("Shop outbox failed (will try again): {}", e.getMessage());
        }
    }

    public void send() {
        for (Shop shop : shops.findOutstanding(PageRequest.of(0, 50))) {
            if (shop.needsSync()) {
                int round = shop.getSyncRound();
                boolean open = shop.getStatus() == ShopStatus.APPROVED;
                if (catalog.updateSeller(shop.getId(), new SellerUpdate(shop.getOwnerUsername(), shop.getName(), shop.getSlug(), open,
                        open && shop.isOnHoliday(), shop.isVerified()))) {
                    shops.markSynced(shop.getId(), round);
                }
            }
            if (shop.getPendingEmail() != null) {
                int round = shop.getEmailRound();
                String event = shop.getPendingEmail();
                SellerEmail email = new SellerEmail("shop-" + shop.getId() + "-" + round + "-" + event, shop.getContactEmail(),
                        event, shop.getId(), shop.getName(), shop.getSlug(), shop.getOwnerUsername(), shop.getEmailNote());
                if (notifications.sellerEmail(email)) {
                    shops.markEmailed(shop.getId(), round);
                }
            }
            if (shop.getPendingVerificationEmail() != null) {
                int round = shop.getVerificationEmailRound();
                String event = shop.getPendingVerificationEmail();
                SellerEmail email = new SellerEmail("shop-" + shop.getId() + "-v" + round + "-" + event, shop.getContactEmail(),
                        event, shop.getId(), shop.getName(), shop.getSlug(), shop.getOwnerUsername(), shop.getVerificationNote());
                if (notifications.sellerEmail(email)) {
                    shops.markVerificationEmailed(shop.getId(), round);
                }
            }
            if (shop.isVerificationAdminPending()) {
                int round = shop.getVerificationRound();
                // decided before the email went out, or nobody to tell: nothing to send
                boolean sent = shop.getVerification() != VerificationStatus.SUBMITTED || adminEmails.stream().allMatch(to ->
                        notifications.sellerEmail(new SellerEmail("shop-" + shop.getId() + "-docs-" + round + "-" + shortHash(to), to,
                                "VERIFICATION_SUBMITTED", shop.getId(), shop.getName(), shop.getSlug(), shop.getOwnerUsername(), null)));
                if (sent) {
                    shops.markVerificationAdminsEmailed(shop.getId(), round);
                }
            }
            if (shop.isAdminEmailPending()) {
                int round = shop.getApplicationRound();
                // decided before the email went out, or nobody to tell: nothing to send
                boolean sent = shop.getStatus() != ShopStatus.PENDING || adminEmails.stream().allMatch(to -> notifications.sellerEmail(
                        new SellerEmail("shop-" + shop.getId() + "-applied-" + round + "-" + shortHash(to), to, "APPLIED", shop.getId(),
                                shop.getName(), shop.getSlug(), shop.getOwnerUsername(), null)));
                if (sent) {
                    shops.markAdminsEmailed(shop.getId(), round);
                }
            }
        }
    }

    /** Keeps each admin's email key short and distinct (addresses can be up to 254 characters). */
    static String shortHash(String address) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(address.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
