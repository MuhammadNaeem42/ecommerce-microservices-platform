package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.entity.Product;
import com.dosh.ecommerce.commondataservice.entity.StockReservation;
import com.dosh.ecommerce.commondataservice.exception.ApiException;
import com.dosh.ecommerce.commondataservice.repository.ProductRepository;
import com.dosh.ecommerce.commondataservice.repository.ProductVariantRepository;
import com.dosh.ecommerce.commondataservice.repository.StockReservationRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Takes and returns stock for paid orders. Called by payment-service with the order reference, so every
 * call is idempotent: retrying a reserve or a release never changes stock twice. For a product with colours
 * and sizes, stock is taken from the chosen variant and from the product's total together.
 */
@Service
public class StockService {

    /** A line of a reservation: a product, or one colour/size of it. */
    record Key(Long productId, Long variantId) implements Comparable<Key> {
        private static final Comparator<Key> ORDER = Comparator.comparing(Key::productId)
                .thenComparing(Key::variantId, Comparator.nullsFirst(Comparator.naturalOrder()));

        @Override
        public int compareTo(Key other) {
            return ORDER.compare(this, other);
        }

        String label() {
            return variantId == null ? String.valueOf(productId) : productId + ":" + variantId;
        }
    }

    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final StockReservationRepository reservations;
    private final CatalogCache cache;

    public StockService(ProductRepository products, ProductVariantRepository variants,
                        StockReservationRepository reservations, CatalogCache cache) {
        this.products = products;
        this.variants = variants;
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
        SortedMap<Key, Integer> wanted = new TreeMap<>();
        request.items().forEach(i -> wanted.merge(new Key(i.productId(), i.variantId()), i.quantity(), Integer::sum));

        // Per product (in id order): the product's total first, then each chosen variant in id order.
        Map<Long, List<Map.Entry<Key, Integer>>> byProduct = wanted.entrySet().stream()
                .collect(Collectors.groupingBy(e -> e.getKey().productId(), TreeMap::new, Collectors.toList()));
        Map<String, String> shortages = new LinkedHashMap<>();
        byProduct.forEach((productId, lines) -> {
            int total = lines.stream().mapToInt(Map.Entry::getValue).sum();
            boolean plainLine = lines.stream().anyMatch(e -> e.getKey().variantId() == null);
            if (plainLine && variants.existsByProductId(productId)) {
                shortages.put(String.valueOf(productId), "Choose a colour or size");
                return;
            }
            boolean totalTaken = products.takeStock(productId, total) == 1;
            boolean variantShort = false;
            for (Map.Entry<Key, Integer> line : lines) { // checked even if the total fell short, to name the size
                Key key = line.getKey();
                if (key.variantId() != null && variants.takeStock(key.variantId(), productId, line.getValue()) == 0) {
                    int available = variants.findByIdAndProductId(key.variantId(), productId)
                            .map(v -> v.getStock()).orElse(0);
                    shortages.put(key.label(), "Requested " + line.getValue() + ", available " + available);
                    variantShort = true;
                }
            }
            if (!totalTaken && !variantShort) {
                int available = products.findById(productId).map(Product::getStock).orElse(0);
                shortages.put(String.valueOf(productId), "Requested " + total + ", available " + available);
            }
        });
        if (!shortages.isEmpty()) {
            // The exception rolls back every decrement made above.
            throw new ApiException(HttpStatus.CONFLICT, "Not enough stock for some items.", shortages);
        }

        reservations.save(new StockReservation(request.orderRef(), wanted.entrySet().stream()
                .map(e -> new StockReservation.Line(e.getKey().productId(), e.getKey().variantId(), e.getValue()))
                .toList()));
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
            // Same lock order as reserve: the product's row, then its variants in id order.
            Map<Long, List<StockReservation.Line>> byProduct = lines.stream()
                    .sorted(Comparator.comparing(StockReservation.Line::getVariantId,
                            Comparator.nullsFirst(Comparator.naturalOrder())))
                    .collect(Collectors.groupingBy(StockReservation.Line::getProductId, TreeMap::new, Collectors.toList()));
            byProduct.forEach((productId, productLines) -> {
                products.lockRow(productId);
                int returned = 0;
                int unsold = 0;
                for (StockReservation.Line l : productLines) {
                    if (l.getVariantId() == null || variants.returnStock(l.getVariantId(), l.getQuantity()) == 1) {
                        returned += l.getQuantity();
                    } else {
                        unsold += l.getQuantity(); // the colour/size was deleted since: the total no longer includes it
                    }
                }
                if (returned > 0) {
                    products.returnStock(productId, returned);
                }
                if (unsold > 0) {
                    products.unsell(productId, unsold);
                }
            });
            cache.invalidate();
        }
        return new StockResult(request.orderRef(), StockReservation.Status.RELEASED.name());
    }
}
