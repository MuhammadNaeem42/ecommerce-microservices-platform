package com.dosh.ecommerce.discountservice.service;

import com.dosh.ecommerce.discountservice.client.CatalogClient;
import com.dosh.ecommerce.discountservice.client.CatalogClient.CatalogProduct;
import com.dosh.ecommerce.discountservice.dto.DiscountDtos.*;
import com.dosh.ecommerce.discountservice.entity.DiscountCode;
import com.dosh.ecommerce.discountservice.entity.DiscountType;
import com.dosh.ecommerce.discountservice.entity.Redemption;
import com.dosh.ecommerce.discountservice.entity.RedemptionStatus;
import com.dosh.ecommerce.discountservice.exception.ApiException;
import com.dosh.ecommerce.discountservice.repository.DiscountCodeRepository;
import com.dosh.ecommerce.discountservice.repository.RedemptionRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

import static com.dosh.ecommerce.discountservice.service.Money.fromCents;
import static com.dosh.ecommerce.discountservice.service.Money.toCents;

/**
 * Discount codes and the orders that use them. A code only reduces the item subtotal (never delivery or fees) and
 * never below zero. payment-service asks for a quote while pricing an order, then redeems the code for the saved
 * order; a card checkout holds its use while the customer pays, and a cancelled order releases it.
 */
@Service
public class DiscountService {

    private final DiscountCodeRepository codes;
    private final RedemptionRepository redemptions;
    private final CatalogClient catalog;
    private final String currency;
    private final Duration hold;
    private final Clock clock;

    public DiscountService(DiscountCodeRepository codes, RedemptionRepository redemptions, CatalogClient catalog,
                           @Value("${discount.currency:usd}") String currency,
                           @Value("${discount.hold-minutes:30}") long holdMinutes, Optional<Clock> clock) {
        this.codes = codes;
        this.redemptions = redemptions;
        this.catalog = catalog;
        this.currency = currency.toUpperCase(Locale.ROOT);
        this.hold = Duration.ofMinutes(holdMinutes);
        this.clock = clock.orElse(Clock.systemUTC());
    }

    /** Upper-cased and trimmed; null when blank. */
    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /** What the code takes off this bag, priced from the catalog. Nothing is recorded. */
    @Transactional(readOnly = true)
    public CheckResponse check(CheckRequest request, String username) {
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        request.items().forEach(i -> quantities.merge(i.productId(), i.quantity(), Integer::sum));
        Map<Long, CatalogProduct> products = catalog.lookup(quantities.keySet());
        long subtotal = 0;
        for (Map.Entry<Long, Integer> line : quantities.entrySet()) {
            CatalogProduct p = products.get(line.getKey());
            if (p != null && p.active() && p.price() != null && p.price().signum() > 0) {
                subtotal = Math.addExact(subtotal, Math.multiplyExact(toCents(p.price()), line.getValue()));
            }
        }
        Quote quote = quote(request.code(), subtotal, request.email(), username);
        return new CheckResponse(quote.code(), quote.label(), fromCents(subtotal), fromCents(quote.discountCents()));
    }

    @Transactional(readOnly = true)
    public Quote quote(String rawCode, long subtotalCents, String email, String username) {
        DiscountCode d = codes.findByCode(Objects.requireNonNullElse(normalize(rawCode), ""))
                .filter(DiscountCode::isActive).orElseThrow(() -> refused("This code is not valid."));
        return evaluate(d, subtotalCents, email(email), blankToNull(username));
    }

    /**
     * Records the order's use of the code. Sending the same order again returns the first answer, so payment-service
     * can retry safely. The code's row is locked meanwhile, so two orders cannot both take its last use.
     */
    @Transactional
    public Quote redeem(RedeemRequest r) {
        Optional<Redemption> existing = redemptions.findByOrderRef(r.orderRef());
        if (existing.isPresent() && existing.get().getStatus() != RedemptionStatus.RELEASED) {
            Redemption e = existing.get();
            return new Quote(e.getCode(), codes.findByCode(e.getCode()).map(this::label).orElse(e.getCode()),
                    e.getDiscountCents());
        }
        DiscountCode d = codes.lockByCode(Objects.requireNonNullElse(normalize(r.code()), ""))
                .filter(DiscountCode::isActive).orElseThrow(() -> refused("This code is not valid."));
        String email = email(r.email());
        String username = blankToNull(r.username());
        Quote quote = evaluate(d, r.subtotalCents(), email, username);
        Redemption redemption = existing.orElseGet(() -> new Redemption(r.orderRef(), d.getCode(), email, username,
                quote.discountCents()));
        if (Boolean.TRUE.equals(r.confirmed())) {
            redemption.setStatus(RedemptionStatus.CONFIRMED);
            redemption.setHoldUntil(null);
        } else {
            redemption.setStatus(RedemptionStatus.HELD);
            redemption.setHoldUntil(clock.instant().plus(hold));
        }
        redemptions.save(redemption);
        return quote;
    }

    /** The order was paid. A hold that ran out is still confirmed: the customer paid the discounted price. */
    @Transactional
    public void confirm(String orderRef) {
        redemptions.findByOrderRef(orderRef).filter(r -> r.getStatus() == RedemptionStatus.HELD).ifPresent(r -> {
            r.setStatus(RedemptionStatus.CONFIRMED);
            r.setHoldUntil(null);
        });
    }

    /** The order was cancelled or dropped: its use goes back. Unknown orders are ignored. */
    @Transactional
    public void release(String orderRef) {
        redemptions.findByOrderRef(orderRef).ifPresent(r -> {
            r.setStatus(RedemptionStatus.RELEASED);
            r.setHoldUntil(null);
        });
    }

    private Quote evaluate(DiscountCode d, long subtotalCents, String email, String username) {
        Instant now = clock.instant();
        if (d.getExpiresAt() != null && !now.isBefore(d.getExpiresAt())) {
            throw refused("This code has expired.");
        }
        if (subtotalCents < d.getMinSubtotalCents()) {
            throw refused("Spend " + money(d.getMinSubtotalCents()) + " or more on items to use this code.");
        }
        if (d.getUsageLimit() != null && redemptions.countUses(d.getCode(), now, null, null) >= d.getUsageLimit()) {
            throw refused("This code has been used up.");
        }
        if (d.isOncePerCustomer() && (email != null || username != null)
                && redemptions.countUses(d.getCode(), now, email, username) > 0) {
            throw refused("You have already used this code.");
        }
        return new Quote(d.getCode(), label(d), discountCents(d, subtotalCents));
    }

    static long discountCents(DiscountCode d, long subtotalCents) {
        long cents = switch (d.getType()) {
            case PERCENT -> BigDecimal.valueOf(subtotalCents).multiply(d.getAmount())
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
            case FIXED -> toCents(d.getAmount());
        };
        return Math.max(0, Math.min(cents, subtotalCents));
    }

    // ---- admin ----

    @Transactional(readOnly = true)
    public List<DiscountView> list() {
        List<DiscountCode> all = codes.findAllByOrderByCreatedAtDesc();
        Map<String, Long> uses = new HashMap<>();
        if (!all.isEmpty()) {
            for (Object[] row : redemptions.usesByCode(all.stream().map(DiscountCode::getCode).toList(), clock.instant())) {
                uses.put((String) row[0], ((Number) row[1]).longValue());
            }
        }
        return all.stream().map(d -> view(d, uses.getOrDefault(d.getCode(), 0L))).toList();
    }

    @Transactional
    public DiscountView create(DiscountRequest request) {
        String code = normalize(request.code());
        if (codes.existsByCode(code)) {
            throw new ApiException(HttpStatus.CONFLICT, "The code " + code + " already exists.");
        }
        DiscountCode d = new DiscountCode();
        d.setCode(code);
        copy(request, d);
        return view(codes.save(d), 0);
    }

    @Transactional
    public DiscountView update(Long id, DiscountRequest request) {
        DiscountCode d = codes.findById(id).orElseThrow(DiscountService::notFound);
        String code = normalize(request.code());
        long uses = redemptions.countUses(d.getCode(), clock.instant(), null, null);
        if (!code.equals(d.getCode())) {
            if (uses > 0) {
                throw new ApiException(HttpStatus.CONFLICT, "Orders already used " + d.getCode()
                        + ", so it cannot be renamed. Create a new code instead.");
            }
            if (codes.existsByCodeAndIdNot(code, id)) {
                throw new ApiException(HttpStatus.CONFLICT, "The code " + code + " already exists.");
            }
            d.setCode(code);
        }
        copy(request, d);
        return view(codes.save(d), uses);
    }

    /** Orders keep the code's name and the amount it took off, so deleting a used code is safe. */
    @Transactional
    public void delete(Long id) {
        if (!codes.existsById(id)) {
            throw notFound();
        }
        codes.deleteById(id);
    }

    // ---- helpers ----

    private void copy(DiscountRequest r, DiscountCode d) {
        if (r.type() == DiscountType.PERCENT && r.amount().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A percentage discount can be at most 100%.",
                    Map.of("amount", "At most 100"));
        }
        d.setType(r.type());
        d.setAmount(r.amount().setScale(2, RoundingMode.HALF_UP));
        d.setDescription(r.description() == null || r.description().isBlank() ? null : r.description().strip());
        d.setMinSubtotalCents(r.minSubtotal() == null ? 0 : toCents(r.minSubtotal()));
        d.setExpiresAt(r.expiresAt());
        d.setUsageLimit(r.usageLimit());
        d.setOncePerCustomer(Boolean.TRUE.equals(r.oncePerCustomer()));
        d.setActive(r.active() == null || r.active());
    }

    private DiscountView view(DiscountCode d, long uses) {
        return new DiscountView(d.getId(), d.getCode(), d.getDescription(), d.getType().name(), d.getAmount(), label(d),
                d.getMinSubtotalCents() > 0 ? fromCents(d.getMinSubtotalCents()) : null, d.getExpiresAt(),
                d.getUsageLimit(), uses, d.isOncePerCustomer(), d.isActive(),
                d.getExpiresAt() != null && !clock.instant().isBefore(d.getExpiresAt()), d.getCreatedAt());
    }

    private String label(DiscountCode d) {
        String off = d.getType() == DiscountType.PERCENT
                ? d.getAmount().stripTrailingZeros().toPlainString() + "% off"
                : money(toCents(d.getAmount())) + " off";
        return d.getMinSubtotalCents() > 0 ? off + " orders of " + money(d.getMinSubtotalCents()) + " or more" : off;
    }

    private String money(long cents) {
        return fromCents(cents).toPlainString() + " " + currency;
    }

    private static String email(String email) {
        return email == null || email.isBlank() ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static ApiException refused(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, message, Map.of("discountCode", message));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Discount code not found.");
    }
}
