package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.entity.Product;
import com.dosh.ecommerce.commondataservice.entity.ProductVariant;
import jakarta.persistence.criteria.*;
import org.springframework.data.jpa.domain.Specification;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Storefront filter. Each set holds slugs (or price-range ids, sizes, colours); an empty set means "any".
 * Values within a set are OR-ed, different sets are AND-ed. Sizes and colours match products that have such a
 * variant in stock (both together when both are chosen: "black in M", not "black, or anything in M"). Words in
 * the search text must each match the product name, brand, category or department.
 */
public record ProductFilter(Set<String> departments, Set<String> categories, Set<String> brands,
                            Set<PriceRange> prices, Set<String> sizes, Set<String> colors, String query,
                            boolean includeInactive, String seller) {

    public enum Facet { DEPARTMENT, CATEGORY, BRAND, PRICE, SIZE, COLOR }

    public static ProductFilter of(String departments, String categories, String brands, String prices, String query) {
        return of(departments, categories, brands, prices, null, null, query, null);
    }

    /** seller: a shop's slug, for that shop's products only (null for any). */
    public static ProductFilter of(String departments, String categories, String brands, String prices,
                                   String sizes, String colors, String query, String seller) {
        return new ProductFilter(split(departments), split(categories), split(brands),
                split(prices).stream().map(PriceRange::fromId).flatMap(Optional::stream)
                        .collect(Collectors.toCollection(() -> EnumSet.noneOf(PriceRange.class))),
                lower(split(sizes)), lower(split(colors)), query == null ? "" : query.trim(), false,
                seller == null || seller.isBlank() ? null : seller.trim().toLowerCase(Locale.ROOT));
    }

    /** Everything, hidden products included (the admin list). */
    public static ProductFilter adminSearch(String query) {
        return new ProductFilter(Set.of(), Set.of(), Set.of(), Set.of(), Set.of(), Set.of(),
                query == null ? "" : query.trim(), true, null);
    }

    public Specification<Product> specification() {
        return specificationExcept(null);
    }

    /** The filter without the given facet's own selection, so a facet can show counts for its other values. */
    public Specification<Product> specificationExcept(Facet excluded) {
        return (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (!includeInactive) {
                predicates.add(cb.isTrue(root.get("active")));
            }
            if (seller != null) {
                predicates.add(cb.equal(root.get("seller").get("slug"), seller));
            }
            if (excluded != Facet.DEPARTMENT && !departments.isEmpty()) {
                predicates.add(root.get("department").get("slug").in(departments));
            }
            if (excluded != Facet.CATEGORY && !categories.isEmpty()) {
                predicates.add(root.get("category").get("slug").in(categories));
            }
            if (excluded != Facet.BRAND && !brands.isEmpty()) {
                predicates.add(root.get("brand").get("slug").in(brands));
            }
            if (excluded != Facet.PRICE && !prices.isEmpty()) {
                Path<BigDecimal> price = root.get("price");
                predicates.add(cb.or(prices.stream().map(r -> inRange(cb, price, r)).toArray(Predicate[]::new)));
            }
            boolean bySize = excluded != Facet.SIZE && !sizes.isEmpty();
            boolean byColor = excluded != Facet.COLOR && !colors.isEmpty();
            if (bySize || byColor) {
                Subquery<Long> sub = cq.subquery(Long.class);
                Root<ProductVariant> v = sub.from(ProductVariant.class);
                List<Predicate> match = new ArrayList<>(List.of(cb.equal(v.get("product"), root), cb.gt(v.get("stock"), 0)));
                if (bySize) {
                    match.add(cb.lower(v.get("size")).in(sizes));
                }
                if (byColor) {
                    match.add(cb.lower(v.get("color")).in(colors));
                }
                sub.select(v.get("id")).where(match.toArray(Predicate[]::new));
                predicates.add(cb.exists(sub));
            }
            for (String word : query.toLowerCase(Locale.ROOT).split("\\s+")) {
                if (word.isBlank()) {
                    continue;
                }
                String like = "%" + escapeLike(word) + "%";
                List<Expression<String>> fields = List.of(root.get("name"), root.get("brand").get("name"),
                        root.get("category").get("name"), root.get("department").get("name"));
                predicates.add(cb.or(fields.stream().map(f -> cb.like(cb.lower(f), like, '\\'))
                        .toArray(Predicate[]::new)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    public static Predicate inRange(CriteriaBuilder cb, Path<BigDecimal> price, PriceRange range) {
        List<Predicate> bounds = new ArrayList<>();
        if (range.min() != null) {
            bounds.add(cb.greaterThanOrEqualTo(price, range.min()));
        }
        if (range.max() != null) {
            bounds.add(cb.lessThan(price, range.max()));
        }
        return cb.and(bounds.toArray(Predicate[]::new));
    }

    private static String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static Set<String> lower(Set<String> values) {
        return values.stream().map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<String> split(String csv) {
        if (csv == null || csv.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                .limit(50).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
