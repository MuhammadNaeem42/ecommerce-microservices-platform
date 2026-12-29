package com.dosh.ecommerce.commondataservice.web;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.service.CatalogCache;
import com.dosh.ecommerce.commondataservice.service.CatalogQueryService;
import com.dosh.ecommerce.commondataservice.service.ProductFilter;
import com.dosh.ecommerce.commondataservice.service.RecommendationService;
import com.dosh.ecommerce.commondataservice.service.SortOption;
import com.dosh.ecommerce.commondataservice.service.StockAlertService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/** Public storefront API. */
@RestController
public class CatalogController {

    private final CatalogQueryService catalog;
    private final RecommendationService recommendations;
    private final CatalogCache cache;
    private final StockAlertService stockAlerts;

    public CatalogController(CatalogQueryService catalog, RecommendationService recommendations, CatalogCache cache,
                             StockAlertService stockAlerts) {
        this.catalog = catalog;
        this.recommendations = recommendations;
        this.cache = cache;
        this.stockAlerts = stockAlerts;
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
                                              @RequestParam(required = false) String sizes,
                                              @RequestParam(required = false) String colors,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(required = false) String seller,
                                              @RequestParam(defaultValue = "newest") String sort,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "24") int size) {
        ProductFilter filter = ProductFilter.of(department, category, brand, price, sizes, colors, q, seller);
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
    /** "Email me when it's back" on a sold-out product or size; anyone can ask (nginx limits how often). */
    @PostMapping("/stock-alerts")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public StockAlertResponse stockAlert(@Valid @RequestBody StockAlertRequest request) {
        return stockAlerts.subscribe(request);
    }

    @GetMapping("/products/lookup")
    public List<ProductSummary> lookup(@RequestParam String ids) {
        List<Long> parsed = Arrays.stream(ids.split(",")).map(String::trim).filter(s -> s.matches("\\d{1,18}"))
                .map(Long::valueOf).distinct().limit(200).toList();
        return catalog.lookup(parsed);
    }

    /**
     * Products similar to basedOn (comma-separated ids, most recent first), leaving out exclude. Public: the
     * ids come from the shopper's own device (recently viewed, bag) or their own orders.
     */
    @GetMapping("/recommendations")
    public Recommendations recommendations(@RequestParam String basedOn,
                                           @RequestParam(defaultValue = "") String exclude,
                                           @RequestParam(defaultValue = "8") int limit) {
        List<Long> seeds = ids(basedOn, 20);
        List<Long> excluded = ids(exclude, 100);
        int size = Math.max(1, Math.min(limit, 24));
        if (seeds.isEmpty()) {
            return new Recommendations(List.of());
        }
        String key = "recommendations:" + seeds + ":" + excluded.stream().sorted().toList() + ":" + size;
        return cache.get(key, Recommendations.class,
                () -> new Recommendations(recommendations.similarTo(seeds, excluded, size)));
    }

    private static List<Long> ids(String csv, int max) {
        return Arrays.stream(csv.split(",")).map(String::trim).filter(s -> s.matches("\\d{1,18}"))
                .map(Long::valueOf).distinct().limit(max).toList();
    }

    @GetMapping("/filters")
    public FilterResponse filters(@RequestParam(required = false) String department,
                                  @RequestParam(required = false) String category,
                                  @RequestParam(required = false) String brand,
                                  @RequestParam(required = false) String price,
                                  @RequestParam(required = false) String sizes,
                                  @RequestParam(required = false) String colors,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(required = false) String seller) {
        ProductFilter filter = ProductFilter.of(department, category, brand, price, sizes, colors, q, seller);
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
