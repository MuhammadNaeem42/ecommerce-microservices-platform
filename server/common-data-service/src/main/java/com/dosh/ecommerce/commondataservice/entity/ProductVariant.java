package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

/**
 * One colour and/or size of a product, with its own stock. A product with variants is sold only by variant;
 * its own stock is then the total of its variants. Price is the product's.
 */
@Entity
@Table(name = "catalog_product_variant", indexes = {
        @Index(name = "idx_variant_product", columnList = "product_id, position"),
        @Index(name = "idx_variant_size", columnList = "size"),
        @Index(name = "idx_variant_color", columnList = "color")
})
public class ProductVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    /** e.g. "Black"; null when the product only comes in sizes. */
    @Column(length = 30)
    private String color;

    /** e.g. "M" or "32"; null when the product only comes in colours. */
    @Column(length = 20)
    private String size;

    @Column(nullable = false)
    private int stock;

    @Column(nullable = false)
    private int soldCount;

    /** Order the admin listed them in: sizes and colours are shown that way. */
    @Column(nullable = false)
    private int position;

    protected ProductVariant() {
    }

    public ProductVariant(Product product) {
        this.product = product;
    }

    public Long getId() { return id; }
    public Product getProduct() { return product; }
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    public String getSize() { return size; }
    public void setSize(String size) { this.size = size; }
    public int getStock() { return stock; }
    public void setStock(int stock) { this.stock = stock; }
    public int getSoldCount() { return soldCount; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }

    /** "Black, M", "M" or "Black". */
    public String label() {
        if (color != null && size != null) {
            return color + ", " + size;
        }
        return color != null ? color : size;
    }
}
