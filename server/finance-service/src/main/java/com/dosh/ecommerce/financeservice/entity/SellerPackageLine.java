package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;

/** One item line of a shop's package, with the commission rate that applied to it. */
@Entity
@Table(name = "finance_package_line")
public class SellerPackageLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "package_id")
    private SellerPackage pkg;

    private Long orderItemId;
    private Long productId;

    @Column(length = 255)
    private String productName;

    @Column(name = "item_option", length = 60)
    private String option;

    private Long categoryId;

    @Column(length = 100)
    private String categoryName;

    private int quantity;
    private long unitPriceCents;
    private long lineTotalCents;
    private int rateBp;
    private long commissionCents;

    protected SellerPackageLine() {
    }

    public SellerPackageLine(Long orderItemId, Long productId, String productName, String option, Long categoryId,
                             String categoryName, int quantity, long unitPriceCents, long lineTotalCents, int rateBp,
                             long commissionCents) {
        this.orderItemId = orderItemId;
        this.productId = productId;
        this.productName = productName;
        this.option = option;
        this.categoryId = categoryId;
        this.categoryName = categoryName;
        this.quantity = quantity;
        this.unitPriceCents = unitPriceCents;
        this.lineTotalCents = lineTotalCents;
        this.rateBp = rateBp;
        this.commissionCents = commissionCents;
    }

    void attach(SellerPackage pkg) {
        this.pkg = pkg;
    }

    public Long getId() { return id; }
    public Long getOrderItemId() { return orderItemId; }
    public Long getProductId() { return productId; }
    public String getProductName() { return productName; }
    public String getOption() { return option; }
    public Long getCategoryId() { return categoryId; }
    public String getCategoryName() { return categoryName; }
    public int getQuantity() { return quantity; }
    public long getUnitPriceCents() { return unitPriceCents; }
    public long getLineTotalCents() { return lineTotalCents; }
    public int getRateBp() { return rateBp; }
    public long getCommissionCents() { return commissionCents; }
}
