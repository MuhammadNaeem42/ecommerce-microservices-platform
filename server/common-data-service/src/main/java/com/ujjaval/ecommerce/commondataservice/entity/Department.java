package com.ujjaval.ecommerce.commondataservice.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Table(name = "catalog_department")
public class Department extends Taxonomy {
}
