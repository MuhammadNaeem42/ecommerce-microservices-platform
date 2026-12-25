package com.ujjaval.ecommerce.searchsuggestionservice;

import java.util.List;

/** The catalog's /search-terms response (only the fields used here). */
public record SearchTerms(List<Ref> departments, List<Ref> categories, List<Ref> brands,
                          List<Pair> departmentCategories, List<Pair> departmentBrands, List<String> productNames) {

    public record Ref(Long id, String name, String slug) {
    }

    public record Pair(Ref first, Ref second) {
    }
}
