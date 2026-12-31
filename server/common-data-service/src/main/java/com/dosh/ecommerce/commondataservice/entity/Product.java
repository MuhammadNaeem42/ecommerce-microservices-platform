package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "catalog_product", indexes = {
        @Index(name = "idx_product_active_created", columnList = "active, createdAt"),
        @Index(name = "idx_product_active_sold", columnList = "active, soldCount"),
        @Index(name = "idx_product_price", columnList = "price")
})
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 5000)
    private String description;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "brand_id")
    private Brand brand;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id")
    private Department department;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    /** The marketplace shop selling it; null for the store's own products. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "seller_id")
    private Seller seller;

    /**
     * True while it is hidden only because its shop is suspended: it comes back when the shop is reinstated.
     * Null otherwise.
     */
    private Boolean pausedWithShop;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    /**
     * Units available to sell. Changed only through StockService and the admin product form. For a product
     * with variants it is the total of their stock.
     */
    @Column(nullable = false)
    private int stock;

    /** Units sold through paid orders; drives the "popular" sort and best sellers. */
    @Column(nullable = false)
    private int soldCount;

    /** Inactive products are hidden from the storefront but kept for the admin. */
    @Column(nullable = false)
    private boolean active = true;

    /** Average of the visible reviews, null until the first one; sent by review-service. */
    @Column(precision = 3, scale = 2)
    private BigDecimal ratingAverage;

    /** Number of visible reviews (null on rows created before reviews existed). */
    private Integer ratingCount;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "catalog_product_image", joinColumns = @JoinColumn(name = "product_id"))
    @OrderColumn(name = "position")
    @Column(name = "url", length = 500, nullable = false)
    private List<String> images = new ArrayList<>();

    /** Colours and sizes, each with its own stock. Empty for a product sold as one item. */
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC, id ASC")
    @BatchSize(size = 60)
    private List<ProductVariant> variants = new ArrayList<>();

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        createdAt = updatedAt = Instant.now();
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public String primaryImage() {
        return images.isEmpty() ? null : images.getFirst();
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Brand getBrand() { return brand; }
    public void setBrand(Brand brand) { this.brand = brand; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }
    public Seller getSeller() { return seller; }
    public void setSeller(Seller seller) { this.seller = seller; }
    public boolean isPausedWithShop() { return Boolean.TRUE.equals(pausedWithShop); }

    /**
     * Saved while its shop isn't selling (suspended or on holiday): hidden for now, and back on sale with the shop if
     * the seller wants it on sale.
     */
    public void holdForShop(boolean wantedOnSale) {
        this.active = false;
        this.pausedWithShop = wantedOnSale ? Boolean.TRUE : null;
    }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public int getStock() { return stock; }
    public void setStock(int stock) { this.stock = stock; }
    public int getSoldCount() { return soldCount; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public BigDecimal getRatingAverage() { return ratingAverage; }
    public int getRatingCount() { return ratingCount == null ? 0 : ratingCount; }
    public void setRating(BigDecimal average, int count) { this.ratingAverage = average; this.ratingCount = count; }
    public List<ProductVariant> getVariants() { return variants; }
    public boolean hasVariants() { return !variants.isEmpty(); }
    public List<String> getImages() { return images; }
    public void setImages(List<String> images) { this.images.clear(); this.images.addAll(images); }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
