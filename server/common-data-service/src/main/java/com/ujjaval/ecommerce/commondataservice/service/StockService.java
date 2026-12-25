package com.ujjaval.ecommerce.commondataservice.service;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.ujjaval.ecommerce.commondataservice.entity.Product;
import com.ujjaval.ecommerce.commondataservice.entity.StockReservation;
import com.ujjaval.ecommerce.commondataservice.exception.ApiException;
import com.ujjaval.ecommerce.commondataservice.repository.ProductRepository;
import com.ujjaval.ecommerce.commondataservice.repository.StockReservationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * Takes and returns stock for paid orders. Called by payment-service with the order reference, so every
 * call is idempotent: retrying a reserve or a release never changes stock twice.
 */
@Service
public class StockService {

    private final ProductRepository products;
    private final StockReservationRepository reservations;
    private final CatalogCache cache;

    public StockService(ProductRepository products, StockReservationRepository reservations, CatalogCache cache) {
        this.products = products;
        this.reservations = reservations;
        this.cache = cache;
    }

    /** All or nothing: if any line is short, nothing is taken and 409 lists what is missing. */
    @Transactional
    public StockResult reserve(ReserveRequest request) {
        Optional<StockReservation> existing = reservations.findByOrderRef(request.orderRef());
        if (existing.isPresent()) {
            return new StockResult(request.orderRef(), existing.get().getStatus().name());
        }

        // Merge duplicate lines and lock rows in id order so concurrent checkouts cannot deadlock.
        SortedMap<Long, Integer> wanted = new TreeMap<>();
        request.items().forEach(i -> wanted.merge(i.productId(), i.quantity(), Integer::sum));

        Map<String, String> shortages = new LinkedHashMap<>();
        for (Map.Entry<Long, Integer> line : wanted.entrySet()) {
            if (products.takeStock(line.getKey(), line.getValue()) == 0) {
                int available = products.findById(line.getKey()).map(Product::getStock).orElse(0);
                shortages.put(String.valueOf(line.getKey()), "Requested " + line.getValue() + ", available " + available);
            }
        }
        if (!shortages.isEmpty()) {
            // The exception rolls back every decrement made above.
            throw new ApiException(HttpStatus.CONFLICT, "Not enough stock for some items.", shortages);
        }

        reservations.save(new StockReservation(request.orderRef(), wanted.entrySet().stream()
                .map(e -> new StockReservation.Line(e.getKey(), e.getValue())).toList()));
        cache.invalidate();
        return new StockResult(request.orderRef(), StockReservation.Status.RESERVED.name());
    }

    @Transactional
    public StockResult release(ReleaseRequest request) {
        StockReservation reservation = reservations.lockByOrderRef(request.orderRef()).orElse(null);
        if (reservation == null) {
            return new StockResult(request.orderRef(), "NOT_FOUND");
        }
        if (reservation.getStatus() == StockReservation.Status.RESERVED) {
            List<StockReservation.Line> lines = List.copyOf(reservation.getLines());
            // Save the status first: the bulk updates below clear the persistence context.
            reservation.markReleased();
            reservations.saveAndFlush(reservation);
            lines.forEach(l -> products.returnStock(l.getProductId(), l.getQuantity()));
            cache.invalidate();
        }
        return new StockResult(request.orderRef(), StockReservation.Status.RELEASED.name());
    }
}
