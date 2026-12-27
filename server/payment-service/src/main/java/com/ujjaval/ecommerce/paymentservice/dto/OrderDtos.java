package com.ujjaval.ecommerce.paymentservice.dto;

import com.ujjaval.ecommerce.paymentservice.entity.DiscountType;
import com.ujjaval.ecommerce.paymentservice.entity.FulfillmentStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {
    }

    // ---- checkout ----

    public record CartItem(@NotNull(message = "Product is missing") Long productId,
                           @NotNull @Min(value = 1, message = "Quantity must be at least 1")
                           @Max(value = 10, message = "At most 10 of each product") Integer quantity) {
    }

    public record ShippingAddress(
            @NotBlank(message = "First name is required") @Size(max = 60) String firstName,
            @NotBlank(message = "Last name is required") @Size(max = 60) String lastName,
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email") @Size(max = 254) String email,
            @NotBlank(message = "Address is required") @Size(max = 200) String addressLine1,
            @Size(max = 200) String addressLine2,
            @NotBlank(message = "City is required") @Size(max = 100) String city,
            @NotBlank(message = "State is required") @Pattern(regexp = "^[A-Z]{2}$", message = "Use the 2-letter state code")
            String stateCode,
            @NotBlank(message = "ZIP code is required") @Pattern(regexp = "^\\d{5}(-\\d{4})?$", message = "Enter a valid ZIP code")
            String zipCode,
            @NotBlank(message = "Phone is required") @Pattern(regexp = "^\\(?\\d{3}\\)?[-. ]?\\d{3}[-. ]?\\d{4}$",
                    message = "Enter a 10-digit phone number") String phoneNumber) {
    }

    /**
     * expectedTotal (optional): the total the customer saw; the order is refused if the real total differs.
     * discountCode (optional): checked again here, so a code that expired or ran out meanwhile is refused.
     */
    public record CreatePaymentIntentRequest(
            @NotEmpty(message = "Your bag is empty") @Size(max = 50) List<@Valid @NotNull CartItem> items,
            @NotBlank(message = "Choose a delivery option") String shippingOption,
            @NotNull(message = "Shipping address is required") @Valid ShippingAddress shippingAddress,
            @Digits(integer = 9, fraction = 2) BigDecimal expectedTotal,
            @Size(max = 32) String discountCode) {
    }

    public record CreatePaymentIntentResponse(Long orderId, String paymentIntentId, String clientSecret, String currency,
                                              BigDecimal subtotal, BigDecimal discount, BigDecimal deliveryCharge,
                                              BigDecimal total) {
    }

    /** email (optional): lets a once-per-customer code be refused before the customer fills in the form. */
    public record DiscountCheckRequest(
            @NotBlank(message = "Enter a code") @Size(max = 32, message = "Codes are at most 32 characters") String code,
            @NotEmpty(message = "Your bag is empty") @Size(max = 50) List<@Valid @NotNull CartItem> items,
            @Email @Size(max = 254) String email) {
    }

    /** label: what the code does, e.g. "15% off" or "10.00 USD off orders of 50.00 USD or more". */
    public record DiscountCheckResponse(String code, String label, BigDecimal subtotal, BigDecimal discount) {
    }

    public record ConfirmPaymentRequest(@NotNull Long orderId, @NotBlank String paymentIntentId) {
    }

    public record ShippingOptionView(String id, String label, BigDecimal price) {
    }

    /** maxOrderTotal is null when there is no limit. Cash on delivery always needs a signed-in account. */
    public record CashOnDeliveryView(boolean enabled, BigDecimal fee, BigDecimal maxOrderTotal) {
    }

    /** enabled: card payments through Stripe are set up. */
    public record PaymentConfig(boolean enabled, String publishableKey, String currency,
                                List<ShippingOptionView> shippingOptions, CashOnDeliveryView cashOnDelivery) {
    }

    // ---- order views ----

    public record ItemView(Long productId, String productName, String brand, String imageUrl, BigDecimal unitPrice,
                           int quantity, BigDecimal lineTotal) {
    }

    public record CardView(String brand, String last4, Long expMonth, Long expYear) {
    }

    public record RefundView(Long id, BigDecimal amount, String reason, String status, String failureMessage,
                             String createdBy, Instant createdAt) {
    }

    /** cancellable: the customer can still cancel it from My orders. */
    public record OrderView(Long orderId, String paymentStatus, String paymentMethod, String fulfillmentStatus,
                            String stockStatus, boolean paymentFailed, String failureReason, String username,
                            String email, ShippingAddress shippingAddress, String shippingOption, String deliveryType,
                            List<ItemView> items, BigDecimal subtotal, String discountCode, BigDecimal discount,
                            BigDecimal deliveryCharge,
                            BigDecimal paymentFee, BigDecimal total,
                            BigDecimal refunded, String currency, String receiptUrl, CardView card,
                            String carrier, String trackingNumber, String cancelReason, List<RefundView> refunds,
                            Instant createdAt, Instant paidAt, Instant shippedAt, Instant deliveredAt,
                            Instant cancelledAt, boolean cancellable) {
    }

    public record OrderRow(Long orderId, String customer, String email, String paymentStatus,
                           String paymentMethod, String fulfillmentStatus, int itemCount, BigDecimal total, BigDecimal refunded,
                           Instant createdAt) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    // ---- administration ----

    public record FulfillmentRequest(@NotNull(message = "Choose a status") FulfillmentStatus status,
                                     @Size(max = 100) String carrier,
                                     @Size(max = 100) String trackingNumber) {
    }

    /** amount null means "everything not refunded yet". */
    public record RefundRequest(@DecimalMin(value = "0.01", message = "Refund at least 0.01")
                                @Digits(integer = 7, fraction = 2) BigDecimal amount,
                                @Size(max = 500) String reason) {
    }

    public record CancelRequest(@Size(max = 500) String reason) {
    }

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

    /** uses: placed, non-cancelled orders with the code (plus card checkouts being paid right now). */
    public record DiscountView(Long id, String code, String description, String type, BigDecimal amount, String label,
                               BigDecimal minSubtotal, Instant expiresAt, Integer usageLimit, long uses,
                               boolean oncePerCustomer, boolean active, boolean expired, Instant createdAt) {
    }

    public record DailySales(LocalDate date, long orders, BigDecimal revenue) {
    }

    public record TopProduct(Long productId, String name, String imageUrl, long quantity, BigDecimal revenue) {
    }

    public record SalesStats(int days, String timeZone, long orders, BigDecimal grossSales, BigDecimal refunds,
                             BigDecimal netSales, BigDecimal averageOrderValue, long awaitingFulfillment,
                             long failedPayments, long cashDueOrders, BigDecimal cashDue, List<DailySales> daily,
                             List<TopProduct> topProducts) {
    }
}
