package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.client.NotificationClient;
import com.dosh.ecommerce.commondataservice.client.NotificationClient.BackInStockEmail;
import com.dosh.ecommerce.commondataservice.client.NotificationClient.StockProduct;
import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.StockAlertRequest;
import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.StockAlertResponse;
import com.dosh.ecommerce.commondataservice.entity.Product;
import com.dosh.ecommerce.commondataservice.entity.ProductVariant;
import com.dosh.ecommerce.commondataservice.entity.StockAlert;
import com.dosh.ecommerce.commondataservice.exception.ApiException;
import com.dosh.ecommerce.commondataservice.repository.ProductRepository;
import com.dosh.ecommerce.commondataservice.repository.StockAlertRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * "Email me when it's back": shoppers leave an email on a sold-out product or size, and a job emails them once
 * when it is in stock again, however it came back (restocked by an admin, a cancelled order, a return).
 */
@Service
public class StockAlertService {

    private static final Logger log = LoggerFactory.getLogger(StockAlertService.class);
    static final int MAX_WAITING_PER_EMAIL = 20;
    private static final Duration KEEP_SENT = Duration.ofDays(30);
    private static final Duration KEEP_WAITING = Duration.ofDays(180);

    private final StockAlertRepository alerts;
    private final ProductRepository products;
    private final NotificationClient notifications;
    private final TransactionTemplate tx;

    public StockAlertService(StockAlertRepository alerts, ProductRepository products, NotificationClient notifications,
                             TransactionTemplate tx) {
        this.alerts = alerts;
        this.products = products;
        this.notifications = notifications;
        this.tx = tx;
    }

    public StockAlertResponse subscribe(StockAlertRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        try {
            return tx.execute(status -> {
                Product product = products.findById(request.productId()).filter(Product::isActive)
                        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Product not found."));
                ProductVariant variant = null;
                if (request.variantId() != null) {
                    variant = product.getVariants().stream().filter(v -> v.getId().equals(request.variantId())).findFirst()
                            .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "That colour or size isn't sold for this product."));
                }
                if ((variant == null ? product.getStock() : variant.getStock()) > 0) {
                    throw new ApiException(HttpStatus.CONFLICT, "It's in stock now. Reload the page to buy it.");
                }
                var existing = alerts.findByProductIdAndVariantKeyAndEmail(product.getId(),
                        request.variantId() == null ? 0 : request.variantId(), email);
                if (existing.isPresent() && existing.get().getNotifiedAt() == null) {
                    return new StockAlertResponse(true);
                }
                if (alerts.countByEmailAndNotifiedAtIsNull(email) >= MAX_WAITING_PER_EMAIL) {
                    throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "You're already waiting for "
                            + MAX_WAITING_PER_EMAIL + " items. You'll get an email as each one comes back.");
                }
                if (existing.isPresent()) {
                    existing.get().renew();
                } else {
                    alerts.saveAndFlush(new StockAlert(product.getId(), request.variantId(), email));
                }
                return new StockAlertResponse(false);
            });
        } catch (DataIntegrityViolationException e) {
            return new StockAlertResponse(true); // the same request twice at once
        }
    }

    /** Emails everyone whose item is back, and forgets old alerts. */
    @Scheduled(fixedDelayString = "${catalog.stock-alerts.interval-ms:60000}",
            initialDelayString = "${catalog.stock-alerts.interval-ms:60000}")
    public void sendDue() {
        tx.executeWithoutResult(status -> {
            int dropped = alerts.deleteOrphans();
            if (dropped > 0) {
                log.info("Dropped {} stock alerts for deleted products, colours or sizes", dropped);
            }
        });
        for (Long id : alerts.findDueIds(PageRequest.of(0, 50))) {
            try {
                send(id);
            } catch (RuntimeException e) {
                log.warn("Back-in-stock email {} failed: {}", id, e.getMessage());
            }
        }
        Instant now = Instant.now();
        tx.executeWithoutResult(status -> alerts.deleteOld(now.minus(KEEP_SENT), now.minus(KEEP_WAITING)));
    }

    void send(Long id) {
        BackInStockEmail email = tx.execute(status -> {
            StockAlert alert = alerts.findById(id).filter(a -> a.getNotifiedAt() == null).orElse(null);
            Product product = alert == null ? null : products.findDetailedById(alert.getProductId()).orElse(null);
            if (product == null) {
                return null;
            }
            String option = product.getVariants().stream().filter(v -> v.getId().equals(alert.getVariantId())).findFirst()
                    .map(v -> String.join(", ", Stream.of(v.getColor(), v.getSize()).filter(Objects::nonNull).toList()))
                    .orElse(null);
            // a new wait after an earlier email gets a new key, so it is not taken for a repeat of the first
            return new BackInStockEmail("stock-alert-" + id + "-" + alert.getRound(), alert.getEmail(),
                    new StockProduct(product.getId(), product.getName(), product.getBrand().getName(), option, product.getPrice()));
        });
        if (email != null && notifications.backInStock(email)) {
            tx.executeWithoutResult(status -> alerts.findById(id).ifPresent(StockAlert::markNotified));
        }
    }

    public long waitingFor(Long productId) {
        return alerts.countByProductIdAndNotifiedAtIsNull(productId);
    }
}
