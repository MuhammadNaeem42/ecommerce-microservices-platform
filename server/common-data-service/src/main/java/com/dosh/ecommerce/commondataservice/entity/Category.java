package com.dosh.ecommerce.commondataservice.entity;

import java.util.HashSet;
import java.util.Set;

import jakarta.persistence.*;

@Entity
@Table(name = "catalog_category")
public class Category extends Taxonomy {

    /** The departments it is offered under; empty: every department. */
    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(name = "catalog_category_department", joinColumns = @JoinColumn(name = "category_id"),
            inverseJoinColumns = @JoinColumn(name = "department_id"))
    private Set<Department> departments = new HashSet<>();

    /** Size chart shown on its products' pages: tab-separated rows, headings first (see SizeGuides). */
    @Lob
    @Column(length = 16_000)
    private String sizeGuide;

    /** Whether products of this department may be filed under it. */
    public boolean allows(Department department) {
        return departments.isEmpty() || departments.stream().anyMatch(d -> d.getId().equals(department.getId()));
    }

    public Set<Department> getDepartments() { return departments; }

    public void setDepartments(Set<Department> departments) {
        this.departments.clear();
        this.departments.addAll(departments);
    }

    public String getSizeGuide() { return sizeGuide; }
    public void setSizeGuide(String sizeGuide) { this.sizeGuide = sizeGuide; }
}
