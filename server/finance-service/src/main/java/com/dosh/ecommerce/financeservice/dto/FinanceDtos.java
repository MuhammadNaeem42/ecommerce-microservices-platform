package com.dosh.ecommerce.financeservice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class FinanceDtos {

    private FinanceDtos() {
    }

    // ---- from payment-service ----

    /** A shop's package as payment-service sees it (amounts in cents). See payment-service's FinanceClient. */
    public record PackageEarnings(@NotNull Long subOrderId, @NotNull Long orderId, @NotBlank @Size(max = 30) String reference,
                                  @NotNull Long sellerId, @Size(max = 60) String sellerName, @Size(max = 3) String currency,
                                  @NotBlank @Size(max = 30) String paymentMethod, @NotBlank @Size(max = 20) String status,
                                  Instant placedAt, Instant deliveredAt, Instant settlesAt, boolean held,
                                  @PositiveOrZero long itemsCents, @PositiveOrZero long discountCents,
                                  @PositiveOrZero long deliveryCents, @PositiveOrZero long cashCollectedCents,
                                  @NotNull @Size(max = 200) List<@Valid @NotNull Line> lines,
                                  @NotNull @Size(max = 100) List<@Valid @NotNull Refund> refunds) {
    }

    public record Line(Long orderItemId, Long productId, @Size(max = 255) String productName, @Size(max = 60) String option,
                       Long categoryId, @Size(max = 100) String categoryName, @Min(1) int quantity,
                       @PositiveOrZero long unitPriceCents, @PositiveOrZero long lineTotalCents) {
    }

    public record Refund(@NotNull Long returnId, Instant refundedAt, @PositiveOrZero long amountCents,
                         @NotNull @Size(max = 200) List<@Valid @NotNull RefundLine> lines) {
    }

    public record RefundLine(Long orderItemId, @Min(1) int quantity) {
    }

    // ---- views ----

    public record PageResponse<T>(List<T> items, long total, int page, int size) {
    }

    /** accountNumber: masked ("•••• 1234"), except in an admin's view of a payout to pay. */
    public record AccountView(String accountTitle, String bankName, String accountNumber, Instant updatedAt) {
    }

    /**
     * available: can be paid out now; pending: from packages still in their return window (or kept back by a return);
     * balance: both. payoutBlocked: why the shop can't ask for a payout now (null if it can).
     */
    public record WalletView(Long sellerId, String shopName, String shopStatus, String currency, BigDecimal available,
                             BigDecimal pending, BigDecimal balance, Instant nextRelease, long heldByReturns,
                             BigDecimal paidOut, PayoutView openPayout, BigDecimal minimumPayout, AccountView bankAccount,
                             String payoutBlocked, boolean bankDetailsAvailable) {
    }

    /** available: counts towards what can be paid out; availableOn: when it will (null if waiting for a return). */
    public record EntryView(Long id, Instant createdAt, String type, String typeLabel, BigDecimal amount, String currency,
                            String orderReference, String description, boolean available, Instant availableOn,
                            boolean held, Long payoutId, String createdBy) {
    }

    public record PayoutView(Long id, Long sellerId, String shopName, BigDecimal amount, String currency, String status,
                             String accountTitle, String bankName, String accountNumber, Instant requestedAt,
                             String requestedBy, Instant decidedAt, String decidedBy, String transferReference,
                             String note) {
    }

    public record StatementTotal(String type, String label, BigDecimal amount) {
    }

    public record StatementLine(Long id, Instant date, String type, String label, String orderReference,
                                String description, BigDecimal amount, BigDecimal balance) {
    }

    /** One calendar month of a shop's ledger, in the store's time zone. */
    public record StatementView(Long sellerId, String shopName, String month, String timeZone, Instant from, Instant to,
                                String currency, BigDecimal opening, BigDecimal closing, List<StatementTotal> totals,
                                List<StatementLine> lines) {
    }

    /** id: the category's or shop's id (null for the standard rate). rate: a percentage. */
    public record RateView(Long id, String name, BigDecimal rate, Instant since) {
    }

    /** rate: null when the rule was removed. */
    public record RuleChange(Long id, Instant at, String scope, Long targetId, String name, BigDecimal rate, String by) {
    }

    public record CommissionView(RateView standard, List<RateView> categories, List<RateView> sellers,
                                 List<RuleChange> history) {
    }

    /** The rates that apply to one shop: its own rate replaces the others when set. */
    public record SellerRates(BigDecimal standard, BigDecimal shop, List<RateView> categories) {
    }

    public record SellerFinance(WalletView wallet, SellerRates rates) {
    }

    public record FinanceSummary(int days, String currency, BigDecimal commission, BigDecimal commissionAllTime,
                                 long payoutsWaiting, BigDecimal payoutsWaitingAmount, BigDecimal paidOut,
                                 BigDecimal owedToSellers, BigDecimal owedBySellers, BigDecimal pendingForSellers,
                                 long sellers) {
    }

    public record SellerBalanceRow(Long sellerId, String shopName, String currency, BigDecimal available,
                                   BigDecimal pending, PayoutView openPayout, Instant lastActivity) {
    }

    public record PayoutCounts(long requested) {
    }

    // ---- requests ----

    public record RateRequest(@NotNull(message = "Enter the rate") @DecimalMin(value = "0", message = "The rate can't be negative")
                              @DecimalMax(value = "100", message = "The rate can be at most 100%")
                              @Digits(integer = 3, fraction = 2, message = "Use at most 2 decimals") BigDecimal rate,
                              @Size(max = 100) String name) {
    }

    public record BankAccountRequest(@NotBlank(message = "Enter the name on the account") @Size(max = 100) String accountTitle,
                                     @NotBlank(message = "Enter the bank's name") @Size(max = 100) String bankName,
                                     @NotBlank(message = "Enter the account number or IBAN") @Size(max = 50) String accountNumber) {
    }

    public record PayoutRequest(@NotNull(message = "Enter an amount") @DecimalMin(value = "0.01", message = "Enter an amount")
                                @Digits(integer = 9, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount) {
    }

    public record PaidRequest(@NotBlank(message = "Enter the transfer's reference")
                              @Size(min = 3, max = 100, message = "The reference is 3 to 100 characters") String reference,
                              @Size(max = 500) String note) {
    }

    public record RejectRequest(@NotBlank(message = "Tell the shop why")
                                @Size(min = 3, max = 500, message = "The reason is 3 to 500 characters") String reason) {
    }

    public enum Direction { CREDIT, DEBIT }

    public record AdjustmentRequest(@NotNull(message = "Choose credit or charge") Direction direction,
                                    @NotNull(message = "Enter an amount") @DecimalMin(value = "0.01", message = "Enter an amount")
                                    @Digits(integer = 9, fraction = 2, message = "Use at most 2 decimals") BigDecimal amount,
                                    @NotBlank(message = "Give the reason")
                                    @Size(min = 3, max = 200, message = "The reason is 3 to 200 characters") String reason) {
    }
}
