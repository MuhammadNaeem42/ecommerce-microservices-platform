package com.dosh.ecommerce.discountservice.dto;

import com.dosh.ecommerce.discountservice.entity.DiscountType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class DiscountDtos {

    private DiscountDtos() {
    }

    public record CartItem(@NotNull(message = "Product is missing") Long productId,
                           @NotNull @Min(value = 1, message = "Quantity must be at least 1")
                           @Max(value = 10, message = "At most 10 of each product") Integer quantity) {
    }

    // ---- storefront ----

    /** email (optional): lets a once-per-customer code be refused before the customer fills in the form. */
    public record CheckRequest(
            @NotBlank(message = "Enter a code") @Size(max = 32, message = "Codes are at most 32 characters") String code,
            @NotEmpty(message = "Your bag is empty") @Size(max = 50) List<@Valid @NotNull CartItem> items,
            @Email @Size(max = 254) String email) {
    }

    /** label: what the code does, e.g. "15% off" or "10.00 USD off orders of 50.00 USD or more". */
    public record CheckResponse(String code, String label, BigDecimal subtotal, BigDecimal discount) {
    }

    // ---- payment-service ----

    public record QuoteRequest(@NotBlank @Size(max = 32) String code, @NotNull @PositiveOrZero Long subtotalCents,
                               @Size(max = 254) String email, @Size(max = 100) String username) {
    }

    /** confirmed: cash on delivery (placed now); false for a card checkout, which holds the use while paying. */
    public record RedeemRequest(@NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,40}") String orderRef,
                                @NotBlank @Size(max = 32) String code, @NotNull @PositiveOrZero Long subtotalCents,
                                @Size(max = 254) String email, @Size(max = 100) String username,
                                Boolean confirmed) {
    }

    public record Quote(String code, String label, long discountCents) {
    }

    // ---- administration ----

    /**
     * amount: a percentage (1 to 100) for PERCENT, money for FIXED. Optional values may be left out:
     * oncePerCustomer defaults to false and active to true.
     */
    public record DiscountRequest(
            @NotBlank(message = "Enter a code")
            @Pattern(regexp = "^[A-Za-z0-9_-]{3,32}$", message = "Use 3 to 32 letters, digits, - or _") String code,
            @Size(max = 200) String description,
            @NotNull(message = "Choose a type") DiscountType type,
            @NotNull(message = "Enter an amount") @DecimalMin(value = "0.01", message = "Enter an amount above 0")
            @Digits(integer = 7, fraction = 2) BigDecimal amount,
            @DecimalMin(value = "0", message = "Cannot be negative") @Digits(integer = 7, fraction = 2) BigDecimal minSubtotal,
            Instant expiresAt,
            @Min(value = 1, message = "At least 1") @Max(1_000_000) Integer usageLimit,
            Boolean oncePerCustomer,
            Boolean active) {
    }

    /** uses: confirmed redemptions plus card checkouts being paid right now. */
    public record DiscountView(Long id, String code, String description, String type, BigDecimal amount, String label,
                               BigDecimal minSubtotal, Instant expiresAt, Integer usageLimit, long uses,
                               boolean oncePerCustomer, boolean active, boolean expired, Instant createdAt) {
    }
}
