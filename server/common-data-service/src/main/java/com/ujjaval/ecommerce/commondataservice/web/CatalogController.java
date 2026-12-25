package com.ujjaval.ecommerce.commondataservice.web;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.ujjaval.ecommerce.commondataservice.service.CatalogCache;
import com.ujjaval.ecommerce.commondataservice.service.CatalogQueryService;
import com.ujjaval.ecommerce.commondataservice.service.ProductFilter;
import com.ujjaval.ecommerce.commondataservice.service.SortOption;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Public storefront API. */
@RestController
public class CatalogController {

    private final CatalogQueryService catalog;
    private final CatalogCache cache;

    public CatalogController(CatalogQueryService catalog, CatalogCache cache) {
        this.catalog = catalog;
        this.cache = cache;
    }

    @GetMapping("/home")
    public HomeResponse home() {
        return cache.get("home", HomeResponse.class, catalog::home);
    }

    @GetMapping("/navigation")
    public NavDepartment[] navigation() {
        return cache.get("navigation", NavDepartment[].class, () -> catalog.navigation().toArray(NavDepartment[]::new));
    }

    @GetMapping("/products")
    public PageResponse<ProductCard> products(@RequestParam(required = false) String department,
                                              @RequestParam(required = false) String category,
                                              @RequestParam(required = false) String brand,
                                              @RequestParam(required = false) String price,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(defaultValue = "newest") String sort,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "24") int size) {
        ProductFilter filter = ProductFilter.of(department, category, brand, price, q);
        SortOption sortOption = SortOption.fromId(sort);
        String key = "products:" + filter + ":" + sortOption + ":" + page + ":" + size;
        PageResponse<ProductCard> result = cache.get(key, ProductPage.class,
                () -> ProductPage.of(catalog.search(filter, sortOption, page, size))).toPage();
        return result;
    }

    @GetMapping("/products/{id}")
    public ProductDetail product(@PathVariable Long id) {
        return cache.get("product:" + id, ProductDetail.class, () -> catalog.product(id));
    }

    /** Current price, stock and status of the given products (comma-separated ids). Not cached. */
    @GetMapping("/products/lookup")
    public List<ProductSummary> lookup(@RequestParam String ids) {
        List<Long> parsed = Arrays.stream(ids.split(",")).map(String::trim).filter(s -> s.matches("\\d{1,18}"))
                .map(Long::valueOf).distinct().limit(200).toList();
        return catalog.lookup(parsed);
    }

    @GetMapping("/filters")
    public FilterResponse filters(@RequestParam(required = false) String department,
                                  @RequestParam(required = false) String category,
                                  @RequestParam(required = false) String brand,
                                  @RequestParam(required = false) String price,
                                  @RequestParam(required = false) String q) {
        ProductFilter filter = ProductFilter.of(department, category, brand, price, q);
        return cache.get("filters:" + filter, FilterResponse.class, () -> catalog.filters(filter));
    }

    @GetMapping("/search-terms")
    public SearchTerms searchTerms() {
        return cache.get("search-terms", SearchTerms.class, catalog::searchTerms);
    }

    /** Concrete type for the cache, since generic records cannot be read back by class alone. */
    public record ProductPage(List<ProductCard> items, long total, int page, int size) {
        static ProductPage of(PageResponse<ProductCard> p) {
            return new ProductPage(p.items(), p.total(), p.page(), p.size());
        }

        PageResponse<ProductCard> toPage() {
            return new PageResponse<>(Objects.requireNonNullElse(items, List.of()), total, page, size);
        }
    }
}
