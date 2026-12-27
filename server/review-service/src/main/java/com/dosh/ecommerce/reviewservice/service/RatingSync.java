package com.dosh.ecommerce.reviewservice.service;

import com.dosh.ecommerce.reviewservice.client.CatalogClient;
import com.dosh.ecommerce.reviewservice.entity.ProductRating;
import com.dosh.ecommerce.reviewservice.repository.RatingRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Copies product ratings to the catalog: right after a review changes, and again every half minute for any the
 * catalog did not receive (it was restarting, for example).
 */
@Service
public class RatingSync {

    private final RatingRepository ratings;
    private final CatalogClient catalog;
    private final TransactionTemplate tx;

    public RatingSync(RatingRepository ratings, CatalogClient catalog, PlatformTransactionManager transactions) {
        this.ratings = ratings;
        this.catalog = catalog;
        // after-commit callbacks would otherwise join the finished transaction, and nothing would be saved
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Sends the product's rating once the current transaction has committed. */
    public void sendAfterCommit(Long productId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send(productId);
                }
            });
        } else {
            send(productId);
        }
    }

    @Scheduled(fixedDelayString = "${rating.retry-interval-ms:30000}", initialDelay = 20000)
    public void sendPending() {
        ratings.findBySentToCatalogFalseOrderByUpdatedAtAsc(PageRequest.of(0, 100))
                .forEach(r -> send(r.getProductId()));
    }

    void send(Long productId) {
        ProductRating rating = tx.execute(s -> ratings.findById(productId).orElse(null));
        if (rating == null || rating.isSentToCatalog()) {
            return;
        }
        if (catalog.sendRating(productId, rating.getAverage(), rating.getReviewCount())) {
            tx.executeWithoutResult(s -> ratings.findById(productId).ifPresent(r -> {
                // only if no review changed the numbers in the meantime
                if (r.getUpdatedAt().equals(rating.getUpdatedAt())) {
                    r.setSentToCatalog(true);
                }
            }));
        }
    }
}
