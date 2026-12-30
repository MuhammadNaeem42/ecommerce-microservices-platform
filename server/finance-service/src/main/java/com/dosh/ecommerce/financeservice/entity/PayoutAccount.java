package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;

import java.time.Instant;

/** Where a shop's payouts go. The account number is stored encrypted; only its last 4 characters are kept in clear. */
@Entity
@Table(name = "finance_payout_account")
public class PayoutAccount {

    @Id
    private Long sellerId;

    @Column(nullable = false, length = 100)
    private String accountTitle;

    @Column(nullable = false, length = 100)
    private String bankName;

    @Column(nullable = false, length = 500)
    private String accountNumberEncrypted;

    @Column(nullable = false, length = 4)
    private String accountLast4;

    @Column(nullable = false)
    private Instant updatedAt;

    @Column(length = 100)
    private String updatedBy;

    @Version
    private long version;

    protected PayoutAccount() {
    }

    public PayoutAccount(Long sellerId) {
        this.sellerId = sellerId;
    }

    public void update(String accountTitle, String bankName, String accountNumberEncrypted, String accountLast4, String by) {
        this.accountTitle = accountTitle;
        this.bankName = bankName;
        this.accountNumberEncrypted = accountNumberEncrypted;
        this.accountLast4 = accountLast4;
        this.updatedBy = by;
        this.updatedAt = Instant.now();
    }

    public Long getSellerId() { return sellerId; }
    public String getAccountTitle() { return accountTitle; }
    public String getBankName() { return bankName; }
    public String getAccountNumberEncrypted() { return accountNumberEncrypted; }
    public String getAccountLast4() { return accountLast4; }
    public Instant getUpdatedAt() { return updatedAt; }
}
