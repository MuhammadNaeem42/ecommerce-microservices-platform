package com.dosh.ecommerce.commondataservice.service;

import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.entity.*;
import com.dosh.ecommerce.commondataservice.exception.ApiException;
import com.dosh.ecommerce.commondataservice.repository.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/** Read-only storefront queries. Results are cached in Redis through {@link CatalogCache}. */
@Service
@Transactional(readOnly = true)
public class CatalogQueryService {

    private static final int MAX_PAGE_SIZE = 60;
    private static final int HOME_SHELF_SIZE = 8;

    private final ProductRepository products;
    private final DepartmentRepository departments;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final BannerRepository banners;
    private final RecommendationService recommendations;
    private final EntityManager em;

    public CatalogQueryService(ProductRepository products, DepartmentRepository departments,
                               CategoryRepository categories, BrandRepository brands, BannerRepository banners,
                               RecommendationService recommendations, EntityManager em) {
        this.products = products;
        this.departments = departments;
        this.categories = categories;
        this.brands = brands;
        this.banners = banners;
        this.recommendations = recommendations;
        this.em = em;
    }

    public HomeResponse home() {
        return new HomeResponse(
                banners.findByActiveTrueOrderByPositionAscIdAsc().stream()
                        .map(b -> new BannerView(b.getId(), b.getTitle(), b.getSubtitle(), b.getImageUrl(), b.getLinkUrl()))
                        .toList(),
                categories.findByFeaturedTrueOrderByPositionAscNameAsc().stream().map(CatalogQueryService::tile).toList(),
                brands.findByFeaturedTrueOrderByPositionAscNameAsc().stream().map(CatalogQueryService::tile).toList(),
                products.findByActiveTrueOrderByCreatedAtDescIdDesc(PageRequest.of(0, HOME_SHELF_SIZE)).stream()
                        .map(CatalogQueryService::card).toList(),
                products.findByActiveTrueAndSoldCountGreaterThanOrderBySoldCountDescIdDesc(0,
                        PageRequest.of(0, HOME_SHELF_SIZE)).stream().map(CatalogQueryService::card).toList(),
                products.countByActiveTrue());
    }

    public List<NavDepartment> navigation() {
        Map<Long, List<NavLink>> categoriesByDept = groupLinks(products.countCategoriesByDepartment(), 12);
        Map<Long, List<NavLink>> brandsByDept = groupLinks(products.countBrandsByDepartment(), 10);
        // a department shows up once something is on sale in it, so new ones don't lead shoppers to empty pages
        return departments.findAllByOrderByPositionAscNameAsc().stream()
                .filter(d -> categoriesByDept.containsKey(d.getId()))
                .map(d -> new NavDepartment(d.getName(), d.getSlug(),
                        categoriesByDept.getOrDefault(d.getId(), List.of()),
                        brandsByDept.getOrDefault(d.getId(), List.of())))
                .toList();
    }

    public PageResponse<ProductCard> search(ProductFilter filter, SortOption sort, int page, int size) {
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        Page<Product> result = products.findAll(filter.specification(),
                PageRequest.of(Math.max(page, 0), safeSize, sort.sort()));
        // Load brands and images of the page in one query instead of one per product.
        Map<Long, Product> loaded = products.findByIdIn(result.getContent().stream().map(Product::getId).toList())
                .stream().collect(Collectors.toMap(Product::getId, p -> p));
        List<ProductCard> cards = result.getContent().stream().map(p -> card(loaded.getOrDefault(p.getId(), p))).toList();
        return new PageResponse<>(cards, result.getTotalElements(), result.getNumber(), result.getSize());
    }

    public FilterResponse filters(ProductFilter filter) {
        return new FilterResponse(
                facet(filter, ProductFilter.Facet.DEPARTMENT, "department"),
                facet(filter, ProductFilter.Facet.CATEGORY, "category"),
                facet(filter, ProductFilter.Facet.BRAND, "brand"),
                priceFacet(filter),
                variantFacet(filter, ProductFilter.Facet.SIZE),
                variantFacet(filter, ProductFilter.Facet.COLOR),
                Arrays.stream(SortOption.values()).map(s -> new Option(s.id(), s.label())).toList());
    }

    public ProductDetail product(Long id) {
        Product p = products.findDetailedById(id)
                .filter(Product::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Product not found."));
        List<ProductCard> related = recommendations.similarTo(List.of(p.getId()), List.of(), 4);
        return new ProductDetail(p.getId(), p.getName(), p.getDescription(), p.getPrice(), List.copyOf(p.getImages()),
                ref(p.getBrand()), ref(p.getDepartment()), ref(p.getCategory()), p.getStock(), p.getStock() > 0,
                p.isActive(), related, p.getRatingAverage(), p.getRatingCount(), variants(p),
                SizeGuides.parse(p.getCategory().getSizeGuide()),
                p.getSeller() == null ? null : new Ref(p.getSeller().getId(), p.getSeller().getName(), p.getSeller().getSlug()),
                p.getSeller() != null && p.getSeller().isVerified());
    }

    /** Products by id, including inactive ones (flagged), so the bag and checkout can explain what changed. */
    public List<ProductSummary> lookup(Collection<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        return products.findByIdIn(ids).stream()
                .map(p -> new ProductSummary(p.getId(), p.getName(), p.getPrice(), p.primaryImage(),
                        p.getBrand().getName(), p.getStock(), p.isActive(), p.getRatingAverage(), p.getRatingCount(),
                        variants(p), p.getSeller() == null ? null
                        : new Ref(p.getSeller().getId(), p.getSeller().getName(), p.getSeller().getSlug()),
                        p.getCategory() == null ? null
                        : new Ref(p.getCategory().getId(), p.getCategory().getName(), p.getCategory().getSlug())))
                .toList();
    }

    public SearchTerms searchTerms() {
        List<Object[]> deptCategories = products.countCategoriesByDepartment();
        List<Object[]> deptBrands = products.countBrandsByDepartment();
        Map<Long, Department> depts = departments.findAll().stream().collect(Collectors.toMap(Taxonomy::getId, d -> d));

        Set<Long> usedCategories = deptCategories.stream().map(r -> (Long) r[1]).collect(Collectors.toSet());
        Set<Long> usedBrands = deptBrands.stream().map(r -> (Long) r[1]).collect(Collectors.toSet());
        Set<Long> usedDepts = deptCategories.stream().map(r -> (Long) r[0]).collect(Collectors.toSet());

        return new SearchTerms(
                depts.values().stream().filter(d -> usedDepts.contains(d.getId())).map(CatalogQueryService::ref).toList(),
                categories.findAll().stream().filter(c -> usedCategories.contains(c.getId())).map(CatalogQueryService::ref).toList(),
                brands.findAll().stream().filter(b -> usedBrands.contains(b.getId())).map(CatalogQueryService::ref).toList(),
                pairs(deptCategories, depts),
                pairs(deptBrands, depts),
                products.activeProductNames(PageRequest.of(0, 2000)).stream().distinct().toList());
    }

    // ---- helpers ----

    private List<FacetValue> facet(ProductFilter filter, ProductFilter.Facet facet, String attribute) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root<Product> root = cq.from(Product.class);
        Join<Product, ?> join = root.join(attribute);
        Specification<Product> spec = filter.specificationExcept(facet);
        Predicate where = spec.toPredicate(root, cq, cb);
        Expression<Long> count = cb.count(root);
        cq.multiselect(join.get("slug"), join.get("name"), count)
                .where(where == null ? cb.conjunction() : where)
                .groupBy(join.get("slug"), join.get("name"))
                .orderBy(cb.desc(count), cb.asc(join.get("name")));
        return em.createQuery(cq).setMaxResults(100).getResultList().stream()
                .map(r -> new FacetValue((String) r[0], (String) r[1], (Long) r[2]))
                .toList();
    }

    private List<FacetValue> priceFacet(ProductFilter filter) {
        Specification<Product> spec = filter.specificationExcept(ProductFilter.Facet.PRICE);
        List<FacetValue> result = new ArrayList<>();
        for (PriceRange range : PriceRange.values()) {
            Specification<Product> inRange = (root, cq, cb) -> ProductFilter.inRange(cb, root.get("price"), range);
            long count = products.count(spec.and(inRange));
            result.add(new FacetValue(range.id(), range.label(), count));
        }
        return result;
    }

    /**
     * Sizes (or colours) in stock among the matching products. A size count respects the chosen colours, so with
     * Black selected "M" counts only products that have black in M.
     */
    private List<FacetValue> variantFacet(ProductFilter filter, ProductFilter.Facet facet) {
        boolean bySize = facet == ProductFilter.Facet.SIZE;
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root<Product> root = cq.from(Product.class);
        Join<Product, ProductVariant> v = root.join("variants");
        Path<String> value = v.get(bySize ? "size" : "color");
        List<Predicate> where = new ArrayList<>(List.of(cb.gt(v.get("stock"), 0), cb.isNotNull(value)));
        Predicate spec = filter.specificationExcept(facet).toPredicate(root, cq, cb);
        if (spec != null) {
            where.add(spec);
        }
        Set<String> other = bySize ? filter.colors() : filter.sizes();
        if (!other.isEmpty()) {
            where.add(cb.lower(v.get(bySize ? "color" : "size")).in(other));
        }
        Expression<Long> count = cb.countDistinct(root);
        cq.multiselect(value, count).where(where.toArray(Predicate[]::new)).groupBy(value);
        List<FacetValue> values = em.createQuery(cq).setMaxResults(200).getResultList().stream()
                .map(r -> new FacetValue((String) r[0], (String) r[0], (Long) r[1]))
                .collect(Collectors.toCollection(ArrayList::new));
        values.sort(bySize
                ? Comparator.comparing(FacetValue::name, VariantNames.SIZE_ORDER)
                : Comparator.comparing(FacetValue::count).reversed().thenComparing(FacetValue::name));
        return values;
    }

    static List<VariantView> variants(Product p) {
        return p.getVariants().stream()
                .map(v -> new VariantView(v.getId(), v.getColor(), v.getSize(), v.getStock(), v.getStock() > 0))
                .toList();
    }

    private static Map<Long, List<NavLink>> groupLinks(List<Object[]> rows, int limit) {
        Map<Long, List<NavLink>> result = new HashMap<>();
        for (Object[] r : rows) {
            List<NavLink> links = result.computeIfAbsent((Long) r[0], k -> new ArrayList<>());
            if (links.size() < limit) {
                links.add(new NavLink((String) r[2], (String) r[3], (Long) r[4]));
            }
        }
        return result;
    }

    private static List<SearchTerms.Pair> pairs(List<Object[]> rows, Map<Long, Department> depts) {
        return rows.stream()
                .filter(r -> depts.containsKey((Long) r[0]))
                .map(r -> new SearchTerms.Pair(ref(depts.get((Long) r[0])), new Ref((Long) r[1], (String) r[2], (String) r[3])))
                .toList();
    }

    static ProductCard card(Product p) {
        return new ProductCard(p.getId(), p.getName(), p.getPrice(), p.primaryImage(), p.getBrand().getName(),
                p.getStock(), p.getStock() > 0, p.getRatingAverage(), p.getRatingCount());
    }

    static Tile tile(Taxonomy t) {
        return new Tile(t.getId(), t.getName(), t.getSlug(), t.getImageUrl());
    }

    static Ref ref(Taxonomy t) {
        return new Ref(t.getId(), t.getName(), t.getSlug());
    }
}
