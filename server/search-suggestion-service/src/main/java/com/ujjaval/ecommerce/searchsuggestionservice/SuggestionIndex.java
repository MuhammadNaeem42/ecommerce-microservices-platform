package com.ujjaval.ecommerce.searchsuggestionservice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;

/**
 * In-memory suggestion index, rebuilt from the catalog's /search-terms every minute so that products,
 * brands and categories added in the admin panel show up without a restart.
 */
@Service
public class SuggestionIndex {

    private static final Logger log = LoggerFactory.getLogger(SuggestionIndex.class);
    private static final int MAX_RESULTS = 10;

    private record Entry(Suggestion suggestion, List<String> words, int rank, int position) {
    }

    private final RestClient catalog;
    private final AtomicReference<List<Entry>> entries = new AtomicReference<>(List.of());
    private volatile List<Suggestion> popular = List.of();

    public SuggestionIndex(RestClient.Builder builder, @Value("${catalog.base-url}") String catalogUrl) {
        this.catalog = builder.baseUrl(catalogUrl.replaceAll("/+$", "")).build();
    }

    // Frequent refreshes keep new products searchable within seconds; the catalog serves this list from its cache.
    @Scheduled(fixedDelayString = "${suggestions.refresh-interval-ms:10000}")
    public void refresh() {
        try {
            SearchTerms terms = catalog.get().uri("/search-terms").retrieve().body(SearchTerms.class);
            if (terms != null) {
                rebuild(terms);
            }
        } catch (RestClientException e) {
            log.warn("Could not refresh search suggestions from the catalog (keeping the previous index): {}", e.getMessage());
        }
    }

    void rebuild(SearchTerms terms) {
        List<Entry> built = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (SearchTerms.Ref d : nonNull(terms.departments())) {
            add(built, seen, d.name(), "department", "department=" + enc(d.slug()), 0);
        }
        for (SearchTerms.Ref c : nonNull(terms.categories())) {
            add(built, seen, c.name(), "category", "category=" + enc(c.slug()), 1);
        }
        for (SearchTerms.Ref b : nonNull(terms.brands())) {
            add(built, seen, b.name(), "brand", "brand=" + enc(b.slug()), 1);
        }
        for (SearchTerms.Pair p : nonNull(terms.departmentCategories())) {
            add(built, seen, p.first().name() + " " + p.second().name(), "department-category",
                    "department=" + enc(p.first().slug()) + "&category=" + enc(p.second().slug()), 2);
        }
        for (SearchTerms.Pair p : nonNull(terms.departmentBrands())) {
            add(built, seen, p.first().name() + " " + p.second().name(), "department-brand",
                    "department=" + enc(p.first().slug()) + "&brand=" + enc(p.second().slug()), 3);
        }
        for (String name : nonNull(terms.productNames())) {
            add(built, seen, name, "product", "q=" + enc(name), 4);
        }
        int before = entries.get().size();
        entries.set(List.copyOf(built));
        popular = nonNull(terms.categories()).stream().limit(MAX_RESULTS)
                .map(c -> new Suggestion(c.name(), "category", "category=" + enc(c.slug()))).toList();
        if (built.size() != before) {
            log.info("Search suggestions refreshed: {} entries", built.size());
        }
    }

    /** Suggestions whose words start with every word typed, in any order. */
    public List<Suggestion> suggest(String query) {
        List<String> typed = words(query);
        if (typed.isEmpty()) {
            return popular;
        }
        return entries.get().stream()
                .filter(e -> typed.stream().allMatch(t -> e.words().stream().anyMatch(w -> w.startsWith(t))))
                .sorted(Comparator.comparingInt((Entry e) -> e.words().getFirst().startsWith(typed.getFirst()) ? 0 : 1)
                        .thenComparingInt(Entry::rank)
                        // the catalog lists names in display order and products best-selling first
                        .thenComparingInt(Entry::position))
                .limit(MAX_RESULTS)
                .map(Entry::suggestion)
                .toList();
    }

    private static void add(List<Entry> target, Set<String> seen, String label, String kind, String query, int rank) {
        if (label == null || label.isBlank() || !seen.add(label.toLowerCase(Locale.ROOT) + "|" + query)) {
            return;
        }
        target.add(new Entry(new Suggestion(label, kind, query), words(label), rank, target.size()));
    }

    private static List<String> words(String text) {
        if (text == null) {
            return List.of();
        }
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(w -> !w.isEmpty()).limit(10).toList();
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }
}
