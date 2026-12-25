package com.ujjaval.ecommerce.commondataservice.service;

import com.ujjaval.ecommerce.commondataservice.dto.CatalogDtos.ProductCard;
import com.ujjaval.ecommerce.commondataservice.entity.Product;
import com.ujjaval.ecommerce.commondataservice.entity.Taxonomy;
import com.ujjaval.ecommerce.commondataservice.repository.ProductRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;

/**
 * "You may also like": products similar to the ones a shopper viewed, bought or has in the bag.
 *
 * <p>Each product for sale that shares a category or brand with a seed product gets points for every seed:
 * same category 3, same brand 2, same department 1 (only alongside one of the others, so "Women" alone does
 * not make two products similar). Seeds are given newest first and count less the further back they are,
 * so the last thing viewed steers the list most. Ties go to the better seller, then the newer product.
 */
@Service
@Transactional(readOnly = true)
public class RecommendationService {

    static final int MAX_SEEDS = 20;
    static final int MAX_LIMIT = 24;
    private static final int CANDIDATES = 200;

    private final ProductRepository products;

    public RecommendationService(ProductRepository products) {
        this.products = products;
    }

    public List<ProductCard> similarTo(List<Long> seedIds, Collection<Long> exclude, int limit) {
        List<Long> ordered = seedIds.stream().filter(Objects::nonNull).distinct().limit(MAX_SEEDS).toList();
        if (ordered.isEmpty()) {
            return List.of();
        }
        Map<Long, Product> byId = new HashMap<>();
        products.findWithTaxonomyByIdIn(ordered).forEach(p -> byId.put(p.getId(), p));
        List<Product> seeds = ordered.stream().map(byId::get).filter(Objects::nonNull).toList();
        if (seeds.isEmpty()) {
            return List.of();
        }

        Set<Long> excluded = new HashSet<>(ordered);
        excluded.addAll(exclude);
        List<Product> candidates = products.findSimilarCandidates(ids(seeds, Product::getCategory),
                ids(seeds, Product::getBrand), excluded, PageRequest.of(0, CANDIDATES));

        Map<Long, Double> score = new HashMap<>();
        for (Product c : candidates) {
            double total = 0;
            for (int i = 0; i < seeds.size(); i++) {
                total += similarity(seeds.get(i), c) / (1.0 + i * 0.5);
            }
            score.put(c.getId(), total);
        }
        // candidates arrive best-selling first, and the sort is stable, so equal scores keep that order
        return candidates.stream()
                .sorted(Comparator.comparingDouble((Product c) -> score.get(c.getId())).reversed())
                .limit(Math.max(1, Math.min(limit, MAX_LIMIT)))
                .map(CatalogQueryService::card)
                .toList();
    }

    static int similarity(Product seed, Product candidate) {
        boolean category = sameId(seed.getCategory(), candidate.getCategory());
        boolean brand = sameId(seed.getBrand(), candidate.getBrand());
        if (!category && !brand) {
            return 0;
        }
        return (category ? 3 : 0) + (brand ? 2 : 0) + (sameId(seed.getDepartment(), candidate.getDepartment()) ? 1 : 0);
    }

    private static boolean sameId(Taxonomy a, Taxonomy b) {
        return a != null && b != null && Objects.equals(a.getId(), b.getId());
    }

    private static Set<Long> ids(List<Product> seeds, Function<Product, ? extends Taxonomy> taxonomy) {
        Set<Long> ids = new HashSet<>();
        seeds.forEach(p -> {
            Taxonomy t = taxonomy.apply(p);
            if (t != null) ids.add(t.getId());
        });
        // "in ()" is not valid SQL; -1 matches nothing
        if (ids.isEmpty()) ids.add(-1L);
        return ids;
    }
}
