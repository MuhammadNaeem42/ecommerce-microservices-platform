package com.dosh.ecommerce.paymentservice.dto;

import com.dosh.ecommerce.paymentservice.entity.ReturnReason;
import com.dosh.ecommerce.paymentservice.entity.ReturnStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Returns of delivered items: what customers send and see, and what admins decide. */
public final class ReturnDtos {

    private ReturnDtos() {
    }

    public record ReturnLineRequest(@NotNull(message = "Choose an item") Long orderItemId,
                                    @Min(value = 1, message = "At least 1") @Max(1000) int quantity) {
    }

    public record CreateReturnRequest(
            @NotEmpty(message = "Choose at least one item to return") @Size(max = 50)
            List<@Valid @NotNull ReturnLineRequest> items,
            @NotNull(message = "Choose a reason") ReturnReason reason,
            @Size(max = 500, message = "At most 500 characters") String note) {
    }

    /** option: colour and size, e.g. "Black, M". */
    public record ReturnLineView(Long orderItemId, String productName, String brand, String imageUrl, String option,
                                 BigDecimal unitPrice, int quantity) {
    }

    public record ReturnView(Long id, Long orderId, ReturnStatus status, ReturnReason reason, String customerNote,
                             String storeNote, List<ReturnLineView> items, BigDecimal refund, String restock,
                             Instant createdAt, Instant decidedAt, Instant refundedAt) {
    }

    /** returnable: how many can still be sent back (ordered, minus open and refunded returns). */
    public record ReturnableItem(Long orderItemId, String productName, String brand, String imageUrl, String option,
                                 BigDecimal unitPrice, int ordered, int returnable) {
    }

    /** What the customer sees on the order: whether a return can be opened (and if not, why), and past ones. */
    public record OrderReturns(boolean canReturn, String unavailableReason, Instant returnBy, int windowDays,
                               List<ReturnableItem> items, List<ReturnView> returns) {
    }

    // ---- administration ----

    public record ReturnRow(Long id, Long orderId, String customer, String email, ReturnStatus status,
                            ReturnReason reason, int itemCount, BigDecimal refund, String currency, Instant createdAt) {
    }

    /** suggestedRefund: the items' share of what was paid for goods (after any discount), never delivery. */
    public record AdminReturnView(ReturnView details, String customer, String email, String username,
                                  String paymentMethod, String paymentStatus, BigDecimal orderTotal,
                                  BigDecimal refundable, BigDecimal suggestedRefund, String currency,
                                  String decidedBy) {
    }

    public record ApproveRequest(@Size(max = 500, message = "At most 500 characters") String note) {
    }

    public record RejectRequest(@NotBlank(message = "Tell the customer why") @Size(max = 500, message = "At most 500 characters")
                                String note) {
    }

    public record RefundReturnRequest(@NotNull(message = "Enter the amount to refund")
                                      @DecimalMin(value = "0.00", message = "The amount cannot be negative")
                                      @Digits(integer = 8, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
                                      boolean restock) {
    }

    public record ReturnCounts(long requested, long approved, long refunding) {
    }
}
