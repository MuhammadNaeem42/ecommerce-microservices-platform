package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.client.ProductEventsClient;
import com.dosh.ecommerce.commondataservice.entity.ProductDeletion;
import com.dosh.ecommerce.commondataservice.repository.ProductDeletionRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Passes product deletions on to review-service and wishlist-service: right after the delete commits, and again
 * every half minute until both have answered.
 */
@Service
public class ProductDeletions {

    private final ProductDeletionRepository pending;
    private final ProductEventsClient events;
    private final TransactionTemplate tx;

    public ProductDeletions(ProductDeletionRepository pending, ProductEventsClient events,
                            PlatformTransactionManager transactions) {
        this.pending = pending;
        this.events = events;
        this.tx = new TransactionTemplate(transactions);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Call inside the transaction that deletes the product. */
    public void record(Long productId) {
        pending.save(new ProductDeletion(productId));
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

    @Scheduled(fixedDelayString = "${catalog.deletions.retry-interval-ms:30000}", initialDelay = 20000)
    public void sendPending() {
        tx.execute(s -> pending.findAllByOrderByDeletedAtAsc(PageRequest.of(0, 100))).forEach(d -> send(d.getProductId()));
    }

    void send(Long productId) {
        ProductDeletion deletion = tx.execute(s -> pending.findById(productId).orElse(null));
        if (deletion == null) {
            return;
        }
        boolean reviews = deletion.isReviewsCleared() || events.clearReviews(productId);
        boolean savedItems = deletion.isSavedItemsCleared() || events.clearSavedItems(productId);
        tx.executeWithoutResult(s -> pending.findById(productId).ifPresent(d -> {
            if (reviews && savedItems) {
                pending.delete(d);
            } else {
                d.setReviewsCleared(reviews);
                d.setSavedItemsCleared(savedItems);
            }
        }));
    }
}
