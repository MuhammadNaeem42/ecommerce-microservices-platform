package com.dosh.ecommerce.commondataservice.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "catalog_category")
public class Category extends Taxonomy {

    /** Size chart shown on its products' pages: tab-separated rows, headings first (see SizeGuides). */
    @Lob
    @Column(length = 16_000)
    private String sizeGuide;

    public String getSizeGuide() { return sizeGuide; }
    public void setSizeGuide(String sizeGuide) { this.sizeGuide = sizeGuide; }
}
