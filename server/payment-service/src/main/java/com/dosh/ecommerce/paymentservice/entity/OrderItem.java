package com.dosh.ecommerce.paymentservice.entity;

import jakarta.persistence.*;

/** A copy of the product as it was sold, so later catalog changes never alter past orders. */
@Entity
@Table(name = "customer_order_item")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private CustomerOrder order;

    /** The package it is sent in (one per seller). Null only on orders from before packages, until startup fills it. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sub_order_id")
    private SubOrder subOrder;

    @Column(nullable = false)
    private Long productId;

    @Column(nullable = false)
    private String productName;

    private String brand;

    @Column(length = 500)
    private String imageUrl;

    private long unitPriceCents;

    private int quantity;

    /** The colour/size sold, for products that come in several (copied, like the name). */
    private Long variantId;

    @Column(length = 30)
    private String color;

    @Column(length = 20)
    private String size;

    /** The product's category when it was bought (null for older orders): marketplace commission can depend on it. */
    private Long categoryId;

    @Column(length = 100)
    private String categoryName;

    public long getLineTotalCents() {
        return Math.multiplyExact(unitPriceCents, quantity);
    }

    public Long getId() { return id; }
    public CustomerOrder getOrder() { return order; }
    void setOrder(CustomerOrder order) { this.order = order; }
    public SubOrder getSubOrder() { return subOrder; }
    public void setSubOrder(SubOrder subOrder) { this.subOrder = subOrder; }

    /** Whether it is sent in that package (compared by id: a lazily loaded package can be a proxy). */
    public boolean belongsTo(SubOrder s) {
        return subOrder == s || (subOrder != null && s.getId() != null && s.getId().equals(subOrder.getId()));
    }
    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public String getBrand() { return brand; }
    public void setBrand(String brand) { this.brand = brand; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public long getUnitPriceCents() { return unitPriceCents; }
    public void setUnitPriceCents(long unitPriceCents) { this.unitPriceCents = unitPriceCents; }
    public int getQuantity() { return quantity; }
    public void setQuantity(int quantity) { this.quantity = quantity; }
    public Long getVariantId() { return variantId; }
    public void setVariantId(Long variantId) { this.variantId = variantId; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public String getSize() { return size; }
    public void setSize(String size) { this.size = size; }

    /** "Black, M", "M", "Black", or null for a product sold as one item. */
    public String getVariantLabel() {
        return color == null ? size : size == null ? color : color + ", " + size;
    }

    public Long getCategoryId() { return categoryId; }
    public String getCategoryName() { return categoryName; }

    public void setCategory(Long categoryId, String categoryName) {
        this.categoryId = categoryId;
        this.categoryName = categoryName;
    }
}
