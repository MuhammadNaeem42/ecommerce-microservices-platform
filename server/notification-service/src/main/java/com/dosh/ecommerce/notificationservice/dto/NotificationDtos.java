package com.dosh.ecommerce.notificationservice.dto;

import com.dosh.ecommerce.notificationservice.entity.EmailKind;
import com.dosh.ecommerce.notificationservice.entity.EmailStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public enum OrderEvent { PLACED, SHIPPED, DELIVERED, CANCELLED }

    /** key: the same key twice sends one email (callers retry until they hear back). */
    public record OrderEmailRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Email @Size(max = 254) String to,
            @NotNull OrderEvent event,
            @NotNull @Valid OrderDetails order) {
    }

    /**
     * The order as the customer should see it. paymentMethod: CARD or CASH_ON_DELIVERY. signedIn: the order
     * belongs to an account, so the email can link to it.
     */
    public record OrderDetails(
            @NotNull Long orderId,
            @Size(max = 60) String firstName,
            @Size(max = 60) String lastName,
            boolean signedIn,
            @NotBlank String paymentMethod,
            @NotEmpty @Size(max = 100) List<@Valid @NotNull Item> items,
            @NotNull BigDecimal subtotal,
            @Size(max = 40) String discountCode,
            BigDecimal discount,
            @Size(max = 100) String deliveryType,
            BigDecimal deliveryCharge,
            BigDecimal paymentFee,
            @NotNull BigDecimal total,
            BigDecimal refunded,
            @Size(max = 3) String currency,
            @Valid Address address,
            @Size(max = 100) String carrier,
            @Size(max = 100) String trackingNumber,
            @Size(max = 500) String cancelReason,
            Instant returnBy) {
    }

    /** option: the colour/size, e.g. "Black, M". */
    public record Item(@NotBlank @Size(max = 255) String name, @Size(max = 255) String brand,
                       @Size(max = 60) String option, @Min(1) int quantity, @NotNull BigDecimal unitPrice,
                       @NotNull BigDecimal lineTotal) {
    }

    public record Address(@Size(max = 255) String line1, @Size(max = 255) String line2, @Size(max = 100) String city,
                          @Size(max = 10) String state, @Size(max = 20) String zip) {
    }

    public enum ReturnEvent { APPROVED, REJECTED, REFUNDED }

    /** A decision on a customer's return. key: as for orders, one email per key. */
    public record ReturnEmailRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Email @Size(max = 254) String to,
            @NotNull ReturnEvent event,
            @NotNull @Valid ReturnDetails details) {
    }

    /**
     * storeNote: what the store wrote to the customer (how to send the items back, or why the return was turned
     * down). refund: what was paid back, once refunded. paymentMethod: CARD or CASH_ON_DELIVERY.
     */
    public record ReturnDetails(
            @NotNull Long returnId,
            @NotNull Long orderId,
            @Size(max = 60) String firstName,
            @NotEmpty @Size(max = 100) List<@Valid @NotNull ReturnItem> items,
            @Size(max = 500) String storeNote,
            BigDecimal refund,
            @Size(max = 3) String currency,
            @NotBlank String paymentMethod) {
    }

    public record ReturnItem(@NotBlank @Size(max = 255) String name, @Size(max = 255) String brand,
                             @Size(max = 60) String option, @Min(1) int quantity) {
    }

    /** Someone asked to be told when a sold-out product (or one colour/size of it) is back. */
    public record BackInStockEmailRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Email @Size(max = 254) String to,
            @NotNull @Valid StockProduct product) {
    }

    /** option: the colour/size they wanted, e.g. "Black, M"; empty for any. */
    public record StockProduct(@NotNull Long productId, @NotBlank @Size(max = 255) String name,
                               @Size(max = 255) String brand, @Size(max = 60) String option,
                               @NotNull BigDecimal price, @Size(max = 3) String currency) {
    }

    /**
     * Items that just dropped to the low-stock threshold or below, for the store's staff. alreadyLow: how many other
     * items were low before (and were mentioned in an earlier email).
     */
    public record LowStockEmailRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Email @Size(max = 254) String to,
            @Min(0) int threshold,
            @NotEmpty @Size(max = 200) List<@Valid @NotNull LowStockItem> items,
            @Min(0) int alreadyLow) {
    }

    /** option: the colour/size, e.g. "Black, M"; empty for a product sold as one item. */
    public record LowStockItem(@NotNull Long productId, @NotBlank @Size(max = 255) String name,
                               @Size(max = 60) String option, @Min(0) int stock) {
    }

    public enum SellerEvent { APPLIED, APPROVED, REJECTED, SUSPENDED, REINSTATED }

    /**
     * News about a marketplace shop. APPLIED goes to one of the store's admins; the others go to the seller's contact
     * address. note: the reason the store gave (rejected or suspended).
     */
    public record SellerEmailRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Email @Size(max = 254) String to,
            @NotNull SellerEvent event,
            @NotNull Long shopId,
            @NotBlank @Size(max = 60) String shopName,
            @NotBlank @Size(max = 70) String shopSlug,
            @NotBlank @Size(max = 100) String ownerUsername,
            @Size(max = 500) String note) {
    }

    /** token: the secret from the reset link; it is only put in the email, never shown to admins. */
    public record PasswordResetEmailRequest(
            @NotBlank @Size(max = 120) String key,
            @NotBlank @Email @Size(max = 254) String to,
            @Size(max = 60) String firstName,
            @NotBlank @Size(max = 200) String token,
            @NotNull @Future Instant expiresAt) {
    }

    public record EmailQueued(Long id, EmailStatus status, boolean duplicate) {
    }

    // ---- admin ----

    public record EmailRow(Long id, EmailKind kind, String recipient, String subject, EmailStatus status,
                           int attempts, String lastError, String reference, Instant createdAt, Instant sentAt) {
    }

    /** text: the email as sent, or a note for sensitive emails. */
    public record EmailDetail(Long id, EmailKind kind, String recipient, String subject, EmailStatus status,
                              int attempts, String lastError, String reference, Instant createdAt, Instant sentAt,
                              String text) {
    }

    /** testMailbox: emails go to Mailpit, which keeps them, so customers receive nothing. */
    public record EmailSummary(boolean mailServerConfigured, boolean testMailbox, String from, long pending, long sent,
                               long failed, long expired) {
    }

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }
}
