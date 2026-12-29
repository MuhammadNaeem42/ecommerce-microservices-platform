package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.client.NotificationClient;
import com.dosh.ecommerce.commondataservice.client.NotificationClient.LowStockEmail;
import com.dosh.ecommerce.commondataservice.client.NotificationClient.LowStockItem;
import com.dosh.ecommerce.commondataservice.entity.LowStockNotice;
import com.dosh.ecommerce.commondataservice.entity.Product;
import com.dosh.ecommerce.commondataservice.entity.ProductVariant;
import com.dosh.ecommerce.commondataservice.repository.LowStockNoticeRepository;
import com.dosh.ecommerce.commondataservice.repository.ProductRepository;
import com.dosh.ecommerce.commondataservice.repository.ProductVariantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

/**
 * Tells the store's staff (LOW_STOCK_EMAILS) when products or sizes on sale drop to LOW_STOCK_THRESHOLD or below.
 * A job looks every few minutes and sends one email listing what newly dropped; an item is mentioned again only
 * after it has been restocked above the threshold and dropped again. Products with sizes or colours are counted per
 * size/colour, as that is what runs out.
 */
@Service
public class LowStockAlerts {

    private static final Logger log = LoggerFactory.getLogger(LowStockAlerts.class);
    /** Most items in one email; the rest follow on the next run. */
    static final int MAX_ITEMS = 200;

    /** An item down to the threshold or below. variantKey: the variant's id, or 0 for a product without sizes. */
    public record LowItem(Long productId, long variantKey, String name, String option, int stock) {
        String key() {
            return productId + ":" + variantKey;
        }
    }

    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final LowStockNoticeRepository notices;
    private final NotificationClient notifications;
    private final TransactionTemplate tx;
    private final int threshold;
    private final List<String> recipients;

    public LowStockAlerts(ProductRepository products, ProductVariantRepository variants, LowStockNoticeRepository notices,
                          NotificationClient notifications, TransactionTemplate tx,
                          @Value("${catalog.low-stock.threshold:5}") int threshold,
                          @Value("${catalog.low-stock.emails:}") String emails) {
        this.products = products;
        this.variants = variants;
        this.notices = notices;
        this.notifications = notifications;
        this.tx = tx;
        this.threshold = Math.max(0, threshold);
        this.recipients = Arrays.stream((emails == null ? "" : emails).split("[,;\\s]+"))
                .map(e -> e.trim().toLowerCase(Locale.ROOT)).filter(e -> e.matches("[^@\\s]+@[^@\\s]+")).distinct().toList();
        if (recipients.isEmpty()) {
            log.info("Low-stock emails are off: set LOW_STOCK_EMAILS (or ADMIN_EMAILS) to receive them.");
        }
    }

    public int threshold() {
        return threshold;
    }

    @Scheduled(fixedDelayString = "${catalog.low-stock.interval-ms:900000}",
            initialDelayString = "${catalog.low-stock.initial-delay-ms:120000}")
    public void scheduled() {
        try {
            check();
        } catch (RuntimeException e) {
            log.warn("Low-stock check failed (will try again): {}", e.getMessage());
        }
    }

    /** Sends the email for items that newly dropped; returns how many were announced (0 if none, or if sending failed). */
    public int check() {
        if (recipients.isEmpty()) {
            return 0;
        }
        List<LowItem> low = Objects.requireNonNull(tx.execute(status -> lowItems(threshold)));
        Set<String> lowKeys = new HashSet<>();
        low.forEach(i -> lowKeys.add(i.key()));

        // restocked, hidden or deleted since: forget them, so their next drop is announced
        List<LowStockNotice> existing = notices.findAll();
        List<Long> stale = existing.stream().filter(n -> !lowKeys.contains(n.key())).map(LowStockNotice::getId).toList();
        if (!stale.isEmpty()) {
            notices.deleteAllByIdInBatch(stale);
        }
        Set<String> announced = new HashSet<>();
        existing.stream().filter(n -> lowKeys.contains(n.key())).forEach(n -> announced.add(n.key()));

        List<LowItem> fresh = low.stream().filter(i -> !announced.contains(i.key())).limit(MAX_ITEMS).toList();
        if (fresh.isEmpty()) {
            return 0;
        }
        List<LowStockItem> items = fresh.stream()
                .map(i -> new LowStockItem(i.productId(), i.name(), i.option(), i.stock())).toList();
        StringBuilder content = new StringBuilder();
        fresh.forEach(i -> content.append(i.key()).append('=').append(i.stock()).append(';'));
        for (String to : recipients) {
            // the same items and stock for the same person: the same key, so a retry never sends twice
            String key = "low-stock-" + digest(content + to);
            if (!notifications.lowStock(new LowStockEmail(key, to, threshold, items, announced.size()))) {
                return 0; // tried again on the next run; recipients already reached are deduplicated by the key
            }
        }
        notices.saveAll(fresh.stream().map(i -> new LowStockNotice(i.productId(), i.variantKey(), i.stock())).toList());
        log.info("Told {} about {} item(s) running low", recipients.size() == 1 ? "1 person" : recipients.size() + " people", fresh.size());
        return fresh.size();
    }

    /** Everything down to this threshold or below, lowest first. Call inside a transaction. */
    public List<LowItem> lowItems(int threshold) {
        List<LowItem> low = new ArrayList<>();
        for (Product p : products.findLowWithoutVariants(threshold)) {
            low.add(new LowItem(p.getId(), 0, p.getName(), null, p.getStock()));
        }
        for (ProductVariant v : variants.findLow(threshold)) {
            low.add(new LowItem(v.getProduct().getId(), v.getId(), v.getProduct().getName(), v.label(), v.getStock()));
        }
        low.sort(Comparator.comparingInt(LowItem::stock).thenComparing(LowItem::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(i -> i.option() == null ? "" : i.option()));
        return low;
    }

    private static String digest(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
