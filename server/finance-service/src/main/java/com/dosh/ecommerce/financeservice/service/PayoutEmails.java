package com.dosh.ecommerce.financeservice.service;

import com.dosh.ecommerce.financeservice.client.NotificationClient;
import com.dosh.ecommerce.financeservice.client.NotificationClient.PayoutEmail;
import com.dosh.ecommerce.financeservice.client.SellerClient;
import com.dosh.ecommerce.financeservice.client.SellerClient.Found;
import com.dosh.ecommerce.financeservice.client.SellerClient.Lookup;
import com.dosh.ecommerce.financeservice.entity.Payout;
import com.dosh.ecommerce.financeservice.entity.PayoutStatus;
import com.dosh.ecommerce.financeservice.repository.PayoutRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Emails about payouts, retried until notification-service has them: the store's admins hear of each request (so
 * they know to pay it), and the shop hears when it is paid or rejected.
 */
@Component
public class PayoutEmails {

    private static final Logger log = LoggerFactory.getLogger(PayoutEmails.class);

    private final PayoutRepository payouts;
    private final NotificationClient notifications;
    private final SellerClient sellers;
    private final List<String> adminEmails;

    public PayoutEmails(PayoutRepository payouts, NotificationClient notifications, SellerClient sellers,
                        @Value("${finance.admin-emails:}") String adminEmails) {
        this.payouts = payouts;
        this.notifications = notifications;
        this.sellers = sellers;
        this.adminEmails = Arrays.stream((adminEmails == null ? "" : adminEmails).split("[,;\\s]+"))
                .map(e -> e.trim().toLowerCase(Locale.ROOT)).filter(e -> e.matches("[^@\\s]+@[^@\\s]+")).distinct().toList();
    }

    @Scheduled(fixedDelayString = "${finance.outbox-interval-ms:10000}", initialDelayString = "${finance.outbox-initial-delay-ms:15000}")
    public void scheduled() {
        try {
            send();
        } catch (RuntimeException e) {
            log.warn("Payout emails failed (will try again): {}", e.getMessage());
        }
    }

    public void send() {
        for (Payout p : payouts.findByEmailPendingTrueOrderByIdAsc(PageRequest.of(0, 50))) {
            Set<String> sent = p.emailedEvents();
            boolean done = true;
            if (!sent.contains("REQUESTED")) {
                // cancelled before the admins heard of it: nothing to tell them
                boolean told = p.getStatus() == PayoutStatus.CANCELLED || adminEmails.stream().allMatch(to ->
                        notifications.payoutEmail(email(p, "REQUESTED", to, "payout-" + p.getId() + ":REQUESTED:" + shortHash(to))));
                if (told) {
                    sent.add("REQUESTED");
                } else {
                    done = false;
                }
            }
            String decision = p.getStatus() == PayoutStatus.PAID ? "PAID" : p.getStatus() == PayoutStatus.REJECTED ? "REJECTED" : null;
            if (decision != null && !sent.contains(decision)) {
                Lookup shop = sellers.byId(p.getSellerId());
                if (shop.found() == Found.UNAVAILABLE) {
                    done = false;
                } else if (shop.found() == Found.GONE || shop.shop().contactEmail() == null || shop.shop().contactEmail().isBlank()) {
                    sent.add(decision); // nobody to tell
                } else if (notifications.payoutEmail(email(p, decision, shop.shop().contactEmail(), "payout-" + p.getId() + ":" + decision))) {
                    sent.add(decision);
                } else {
                    done = false;
                }
            }
            payouts.markEmailed(p.getId(), p.getVersion(), String.join(",", sent), !done);
        }
    }

    private static PayoutEmail email(Payout p, String event, String to, String key) {
        return new PayoutEmail(key, to, event, p.getId(), p.getSellerName(), Money.fromCents(p.getAmountCents()),
                p.getCurrency(), p.getBankName(), p.getAccountLast4(), p.getTransferReference(), p.getNote());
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
