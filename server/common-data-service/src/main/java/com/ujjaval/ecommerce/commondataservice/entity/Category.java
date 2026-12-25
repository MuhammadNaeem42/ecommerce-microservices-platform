package com.ujjaval.ecommerce.commondataservice.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "catalog_category")
public class Category extends Taxonomy {
}
