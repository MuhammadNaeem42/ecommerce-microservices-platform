package com.ujjaval.ecommerce.paymentservice.service;

import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.DiscountRequest;
import com.ujjaval.ecommerce.paymentservice.dto.OrderDtos.DiscountView;
import com.ujjaval.ecommerce.paymentservice.entity.DiscountCode;
import com.ujjaval.ecommerce.paymentservice.entity.DiscountType;
import com.ujjaval.ecommerce.paymentservice.entity.PaymentStatus;
import com.ujjaval.ecommerce.paymentservice.exception.ApiException;
import com.ujjaval.ecommerce.paymentservice.repository.CustomerOrderRepository;
import com.ujjaval.ecommerce.paymentservice.repository.DiscountCodeRepository;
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

import static com.ujjaval.ecommerce.paymentservice.service.Money.fromCents;
import static com.ujjaval.ecommerce.paymentservice.service.Money.toCents;

/**
 * Discount codes. A code only reduces the item subtotal (never delivery or the cash on delivery fee) and never
 * below zero. Uses are counted from the orders themselves, so a cancelled order gives its use back.
 */
@Service
public class DiscountService {

    /** A card checkout holds a use of the code for this long while the customer pays. */
    static final Duration PENDING_HOLD = Duration.ofMinutes(30);
    static final Set<PaymentStatus> PLACED = EnumSet.of(PaymentStatus.CASH_DUE, PaymentStatus.PAID,
            PaymentStatus.PARTIALLY_REFUNDED, PaymentStatus.REFUNDED);

    public record Applied(String code, long discountCents, String label) {
    }

    private final DiscountCodeRepository codes;
    private final CustomerOrderRepository orders;
    private final String currency;
    private final Clock clock;

    public DiscountService(DiscountCodeRepository codes, CustomerOrderRepository orders,
                           @Value("${stripe.currency:usd}") String currency) {
        this.codes = codes;
        this.orders = orders;
        this.currency = currency.toUpperCase(Locale.ROOT);
        this.clock = Clock.systemUTC();
    }

    /** Upper-cased and trimmed; null when blank. */
    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /**
     * Checks the code against the subtotal and the customer and returns what it takes off. email and username
     * identify the customer for once-per-customer codes (either may be null).
     */
    @Transactional(readOnly = true)
    public Applied apply(String rawCode, long subtotalCents, String email, String username) {
        String code = normalize(rawCode);
        DiscountCode d = code == null ? null : codes.findByCode(code).filter(DiscountCode::isActive).orElse(null);
        if (d == null) {
            throw refused("This code is not valid.");
        }
        Instant now = clock.instant();
        if (d.getExpiresAt() != null && !now.isBefore(d.getExpiresAt())) {
            throw refused("This code has expired.");
        }
        if (subtotalCents < d.getMinSubtotalCents()) {
            throw refused("Spend " + money(d.getMinSubtotalCents()) + " or more on items to use this code.");
        }
        Instant pendingSince = now.minus(PENDING_HOLD);
        if (d.getUsageLimit() != null
                && orders.countDiscountUses(d.getCode(), PLACED, pendingSince, null, null) >= d.getUsageLimit()) {
            throw refused("This code has been used up.");
        }
        String customerEmail = email == null || email.isBlank() ? null : email.strip().toLowerCase(Locale.ROOT);
        if (d.isOncePerCustomer() && (customerEmail != null || username != null)
                && orders.countDiscountUses(d.getCode(), PLACED, pendingSince, customerEmail, username) > 0) {
            throw refused("You have already used this code.");
        }
        return new Applied(d.getCode(), discountCents(d, subtotalCents), label(d));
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
            for (Object[] row : orders.discountUses(all.stream().map(DiscountCode::getCode).toList(), PLACED,
                    clock.instant().minus(PENDING_HOLD))) {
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
        long uses = usesOf(d.getCode());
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

    private long usesOf(String code) {
        return orders.countDiscountUses(code, PLACED, clock.instant().minus(PENDING_HOLD), null, null);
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

    private static ApiException refused(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, message, Map.of("discountCode", message));
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Discount code not found.");
    }
}
