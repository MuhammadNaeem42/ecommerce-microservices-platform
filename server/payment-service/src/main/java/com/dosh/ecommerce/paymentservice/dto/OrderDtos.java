package com.dosh.ecommerce.paymentservice.dto;

import com.dosh.ecommerce.paymentservice.entity.FulfillmentStatus;
import com.dosh.ecommerce.paymentservice.entity.SubOrderStatus;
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

    /** variantId: the chosen colour/size, required for products that come in several. */
    public record CartItem(@NotNull(message = "Product is missing") Long productId,
                           @NotNull @Min(value = 1, message = "Quantity must be at least 1")
                           @Max(value = 10, message = "At most 10 of each product") Integer quantity,
                           Long variantId) {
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
     * discountCode (optional): checked by discount-service, so a code that expired or ran out meanwhile is refused.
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
                           int quantity, BigDecimal lineTotal, Long variantId, String color, String size) {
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
                            Instant cancelledAt, boolean cancellable, List<PackageView> packages) {
    }

    /** A marketplace shop; null where the store itself sells or sends something. */
    public record SellerRef(Long id, String name, String slug) {
    }

    /**
     * One package of an order: one seller's items, sent on their own. status: NEW, ACCEPTED, PACKED, SHIPPED,
     * DELIVERED, REJECTED or CANCELLED. refunded: what a rejected package gave back, or took off a cash order.
     */
    public record PackageView(Long id, int number, SellerRef seller, String status, List<ItemView> items,
                              BigDecimal subtotal, BigDecimal discount, String carrier, String trackingNumber,
                              String rejectReason, BigDecimal refunded, Instant acceptedAt, Instant packedAt,
                              Instant shippedAt, Instant deliveredAt, Instant closedAt) {
    }

    // ---- tracking without an account ----

    public record TrackOrderRequest(
            @NotNull(message = "Enter your order number") @Min(value = 1, message = "Enter your order number") Long orderNumber,
            @NotBlank(message = "Enter the email you ordered with") @Email(message = "Enter a valid email")
            @Size(max = 254) String email) {
        public TrackOrderRequest {
            email = email == null ? null : email.strip();   // pasted with spaces around it
        }
    }

    /** option: colour and size, e.g. "Black, M". */
    public record TrackedItem(String productName, String brand, String imageUrl, String option, int quantity) {
    }

    /**
     * What anyone with the order number and email may see: the state and the items, but only the town it goes
     * to, never the street, phone or card. accountOrder: placed while signed in, so My orders shows the rest.
     */
    public record TrackedOrder(Long orderId, String paymentStatus, String paymentMethod, String fulfillmentStatus,
                               List<TrackedItem> items, BigDecimal total, BigDecimal refunded, String currency,
                               String deliveryType, String city, String stateCode, String carrier,
                               String trackingNumber, String cancelReason, Instant createdAt, Instant paidAt,
                               Instant shippedAt, Instant deliveredAt, Instant cancelledAt, boolean accountOrder,
                               List<TrackedPackage> packages) {
    }

    public record TrackedPackage(int number, SellerRef seller, String status, List<TrackedItem> items, String carrier,
                                 String trackingNumber, String rejectReason, Instant shippedAt, Instant deliveredAt) {
    }

    /** sellers: the shops with items in it (none: only the store's own). */
    public record OrderRow(Long orderId, String customer, String email, String paymentStatus,
                           String paymentMethod, String fulfillmentStatus, int itemCount, BigDecimal total, BigDecimal refunded,
                           Instant createdAt, List<String> sellers) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    // ---- administration ----

    public record FulfillmentRequest(@NotNull(message = "Choose a status") FulfillmentStatus status,
                                     @Size(max = 100) String carrier,
                                     @Size(max = 100) String trackingNumber) {
    }

    public record PackageStatusRequest(@NotNull(message = "Choose a status") SubOrderStatus status,
                                       @Size(max = 100) String carrier,
                                       @Size(max = 100) String trackingNumber) {
    }

    public record RejectRequest(@Size(max = 500, message = "Keep the reason under 500 characters") String reason) {
    }

    public record ShipRequest(@Size(max = 100, message = "Keep the courier under 100 characters") String carrier,
                              @Size(max = 100, message = "Keep the tracking number under 100 characters") String trackingNumber) {
    }

    /** amount null means "everything not refunded yet". */
    public record RefundRequest(@DecimalMin(value = "0.01", message = "Refund at least 0.01")
                                @Digits(integer = 7, fraction = 2) BigDecimal amount,
                                @Size(max = 500) String reason) {
    }

    public record CancelRequest(@Size(max = 500) String reason) {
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

    // ---- the seller panel ----

    /** reference: "16-2", the order and the package's number in it. total: the items less their share of the discount. */
    public record SellerOrderRow(Long id, String reference, Long orderId, int packageNumber, int packageCount,
                                 String status, String customer, String city, String stateCode, int itemCount,
                                 BigDecimal total, String paymentMethod, Instant placedAt) {
    }

    /**
     * A seller's package with what they need to send it. cashToCollect: for cash on delivery, what the courier
     * collects for this package (its items, its share of delivery). orderCancelReason: set when the whole order was
     * cancelled.
     */
    public record SellerOrderView(Long id, String reference, Long orderId, int packageNumber, int packageCount,
                                  String status, String paymentMethod, String paymentStatus, BigDecimal cashToCollect,
                                  List<ItemView> items, BigDecimal subtotal, BigDecimal discount, BigDecimal total,
                                  BigDecimal refunded, ShippingAddress shipTo, String deliveryType, String carrier,
                                  String trackingNumber, String rejectReason, boolean rejectedByStore,
                                  String orderCancelReason, String currency, Instant placedAt, Instant acceptedAt,
                                  Instant packedAt, Instant shippedAt, Instant deliveredAt, Instant closedAt) {
    }

    /** Packages in each step, for the tabs and the dashboard. closed: rejected or cancelled. */
    public record SellerOrderCounts(long newOrders, long accepted, long packed, long shipped, long delivered,
                                    long closed) {
    }

    /** spent: what they paid for this seller's items (after discounts), over orders not rejected or cancelled. */
    public record SellerCustomerRow(String name, String email, String city, String stateCode, long orders, long items,
                                    BigDecimal spent, Instant firstOrderAt, Instant lastOrderAt) {
    }

    /** The seller's dashboard: the last `days` days' sales, all-time customers, and what's waiting. */
    public record SellerSales(int days, long orders, BigDecimal sales, long units, long customers, String currency,
                              SellerOrderCounts counts) {
    }
}
