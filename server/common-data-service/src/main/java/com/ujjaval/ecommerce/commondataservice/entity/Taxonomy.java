package com.ujjaval.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

/** Shared columns of departments, categories and brands. */
@MappedSuperclass
public abstract class Taxonomy {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 80)
    private String name;

    @Column(nullable = false, unique = true, length = 100)
    private String slug;

    /** Tile image for categories, logo for brands; unused for departments. */
    @Column(length = 500)
    private String imageUrl;

    /** Shown on the home page. */
    private boolean featured;

    /** Display order, lowest first. */
    private int position;

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getSlug() { return slug; }
    public void setSlug(String slug) { this.slug = slug; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public boolean isFeatured() { return featured; }
    public void setFeatured(boolean featured) { this.featured = featured; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
}
