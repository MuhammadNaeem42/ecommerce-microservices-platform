package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * A shop asking to be paid. The amount leaves its balance when asked for (so it can't be asked for twice) and comes
 * back if the payout is cancelled or rejected. The bank details are copied in when asked for, so the store pays to
 * the account the shop asked for even if it changes later.
 */
@Entity
@Table(name = "finance_payout", indexes = {@Index(columnList = "sellerId, requestedAt"), @Index(columnList = "status"),
        @Index(columnList = "emailPending")})
public class Payout {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long sellerId;

    @Column(length = 60)
    private String sellerName;

    private long amountCents;

    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PayoutStatus status;

    @Column(nullable = false, length = 100)
    private String accountTitle;

    @Column(nullable = false, length = 100)
    private String bankName;

    @Column(nullable = false, length = 500)
    private String accountNumberEncrypted;

    @Column(nullable = false, length = 4)
    private String accountLast4;

    @Column(nullable = false)
    private Instant requestedAt;

    @Column(length = 100)
    private String requestedBy;

    private Instant decidedAt;

    @Column(length = 100)
    private String decidedBy;

    /** The bank transfer's reference, once paid. */
    @Column(length = 100)
    private String transferReference;

    /** The admin's note to the shop: why it was rejected, or a remark with the payment. */
    @Column(length = 500)
    private String note;

    /** Emails sent so far (REQUESTED, PAID, REJECTED), comma separated. */
    @Column(nullable = false, length = 100)
    private String emailed = "";

    private boolean emailPending;

    @Version
    private long version;

    protected Payout() {
    }

    public Payout(Long sellerId, String sellerName, long amountCents, String currency, PayoutAccount account,
                  String requestedBy) {
        this.sellerId = sellerId;
        this.sellerName = sellerName;
        this.amountCents = amountCents;
        this.currency = currency;
        this.status = PayoutStatus.REQUESTED;
        this.accountTitle = account.getAccountTitle();
        this.bankName = account.getBankName();
        this.accountNumberEncrypted = account.getAccountNumberEncrypted();
        this.accountLast4 = account.getAccountLast4();
        this.requestedBy = requestedBy;
        this.requestedAt = Instant.now();
        this.emailPending = true;
    }

    public void decide(PayoutStatus next, String by, String transferReference, String note) {
        this.status = next;
        this.decidedBy = by;
        this.decidedAt = Instant.now();
        this.transferReference = transferReference;
        this.note = note;
        this.emailPending = true;
    }

    public Set<String> emailedEvents() {
        Set<String> sent = new LinkedHashSet<>();
        Arrays.stream(emailed.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(sent::add);
        return sent;
    }

    public Long getId() { return id; }
    public Long getSellerId() { return sellerId; }
    public String getSellerName() { return sellerName; }
    public long getAmountCents() { return amountCents; }
    public String getCurrency() { return currency; }
    public PayoutStatus getStatus() { return status; }
    public String getAccountTitle() { return accountTitle; }
    public String getBankName() { return bankName; }
    public String getAccountNumberEncrypted() { return accountNumberEncrypted; }
    public String getAccountLast4() { return accountLast4; }
    public Instant getRequestedAt() { return requestedAt; }
    public String getRequestedBy() { return requestedBy; }
    public Instant getDecidedAt() { return decidedAt; }
    public String getDecidedBy() { return decidedBy; }
    public String getTransferReference() { return transferReference; }
    public String getNote() { return note; }
    public String getEmailed() { return emailed; }
    public boolean isEmailPending() { return emailPending; }
    public long getVersion() { return version; }
}
