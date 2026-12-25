package com.ujjaval.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

/** A home page carousel slide. */
@Entity
@Table(name = "catalog_banner")
public class Banner {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 120)
    private String title;

    @Column(length = 200)
    private String subtitle;

    @Column(nullable = false, length = 500)
    private String imageUrl;

    /** Where a click goes: a storefront path such as /products?category=dresses, or an https URL. */
    @Column(length = 500)
    private String linkUrl;

    private int position;

    private boolean active = true;

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSubtitle() { return subtitle; }
    public void setSubtitle(String subtitle) { this.subtitle = subtitle; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public String getLinkUrl() { return linkUrl; }
    public void setLinkUrl(String linkUrl) { this.linkUrl = linkUrl; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
