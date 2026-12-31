package com.dosh.ecommerce.commondataservice.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.dosh.ecommerce.commondataservice.dto.CatalogDtos.*;
import com.dosh.ecommerce.commondataservice.entity.*;
import com.dosh.ecommerce.commondataservice.exception.ApiException;
import com.dosh.ecommerce.commondataservice.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;

/** Catalog changes made in the admin panel. Every change invalidates the storefront cache. */
@Service
@Transactional
public class AdminCatalogService {

    private static final Logger log = LoggerFactory.getLogger(AdminCatalogService.class);

    public enum Kind { DEPARTMENT, CATEGORY, BRAND }

    private static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository products;
    private final DepartmentRepository departments;
    private final CategoryRepository categories;
    private final BrandRepository brands;
    private final BannerRepository banners;
    private final ProductDeletions deletions;
    private final CatalogCache cache;
    private final StockAlertRepository alerts;

    private final LowStockAlerts lowStock;
    private final SellerRepository sellers;

    public AdminCatalogService(ProductRepository products, DepartmentRepository departments,
                               CategoryRepository categories, BrandRepository brands, BannerRepository banners,
                               ProductDeletions deletions, CatalogCache cache, StockAlertRepository alerts,
                               LowStockAlerts lowStock, SellerRepository sellers) {
        this.sellers = sellers;
        this.alerts = alerts;
        this.lowStock = lowStock;
        this.products = products;
        this.departments = departments;
        this.categories = categories;
        this.brands = brands;
        this.banners = banners;
        this.deletions = deletions;
        this.cache = cache;
    }

    // ---- departments, categories, brands ----

    /** Sets or (with empty text) removes a category's size guide. */
    public TaxonomyView updateSizeGuide(Long id, String text) {
        Category category = categories.findById(id).orElseThrow(() -> notFound(Kind.CATEGORY));
        category.setSizeGuide(SizeGuides.normalize(text));
        categories.save(category);
        cache.invalidate();
        return view(category, products.countByCategoryId(id));
    }

    @Transactional(readOnly = true)
    public List<TaxonomyView> listTaxonomy(Kind kind) {
        return repository(kind).findAllByOrderByPositionAscNameAsc().stream()
                .map(t -> view(t, usage(kind).applyAsLong(t.getId()))).toList();
    }

    public TaxonomyView createTaxonomy(Kind kind, TaxonomyRequest request) {
        TaxonomyRepository<? extends Taxonomy> repo = repository(kind);
        String name = request.name().trim();
        ensureNameFree(repo, name, null);
        Taxonomy entity = newInstance(kind).get();
        apply(entity, request, repo);
        applyDepartments(entity, request);
        return view(save(kind, entity), 0);
    }

    public TaxonomyView updateTaxonomy(Kind kind, Long id, TaxonomyRequest request) {
        TaxonomyRepository<? extends Taxonomy> repo = repository(kind);
        Taxonomy entity = repo.findById(id).orElseThrow(() -> notFound(kind));
        ensureNameFree(repo, request.name().trim(), id);
        apply(entity, request, repo);
        applyDepartments(entity, request);
        cache.invalidate();
        return view(entity, usage(kind).applyAsLong(id));
    }

    public void deleteTaxonomy(Kind kind, Long id) {
        TaxonomyRepository<? extends Taxonomy> repo = repository(kind);
        if (!repo.existsById(id)) {
            throw notFound(kind);
        }
        long used = usage(kind).applyAsLong(id);
        if (used > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "It is used by " + used + " product(s). Move or delete those first.");
        }
        if (kind == Kind.DEPARTMENT) {
            // categories offered only under it are then offered everywhere: better than under nothing
            for (Category c : categories.findAll()) {
                if (c.getDepartments().removeIf(d -> d.getId().equals(id))) {
                    categories.save(c);
                }
            }
        }
        repo.deleteById(id);
        cache.invalidate();
    }

    // ---- products ----

    /** Departments, categories or brands to choose from (marketplace sellers' product form). */
    @Transactional(readOnly = true)
    public List<Choice> choices(Kind kind) {
        return repository(kind).findAllByOrderByPositionAscNameAsc().stream()
                .map(t -> new Choice(t.getId(), t.getName(), t.getSlug(), departmentIds(t))).toList();
    }

    /** seller: null for every product, "store" for the store's own, "shops" for marketplace shops', or a shop's id. */
    @Transactional(readOnly = true)
    public PageResponse<AdminProductRow> listProducts(String q, Boolean active, Integer maxStock, String seller,
                                                      int page, int size) {
        // includeInactive = true: the admin list shows hidden products too.
        Specification<Product> spec = ProductFilter.adminSearch(q).specification();
        if ("store".equals(seller)) {
            spec = spec.and((root, cq, cb) -> cb.isNull(root.get("seller")));
        } else if ("shops".equals(seller)) {
            spec = spec.and((root, cq, cb) -> cb.isNotNull(root.get("seller")));
        } else if (seller != null && seller.matches("\\d{1,18}")) {
            Long sellerId = Long.valueOf(seller);
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("seller").get("id"), sellerId));
        }
        if (active != null) {
            spec = spec.and((root, cq, cb) -> cb.equal(root.get("active"), active));
        }
        if (maxStock != null) {
            spec = spec.and((root, cq, cb) -> cb.lessThanOrEqualTo(root.get("stock"), maxStock));
        }
        Page<Product> result = products.findAll(spec, PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE), Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id"))));
        return new PageResponse<>(result.getContent().stream().map(AdminCatalogService::row).toList(),
                result.getTotalElements(), result.getNumber(), result.getSize());
    }

    @Transactional(readOnly = true)
    public AdminProductDetail getProduct(Long id) {
        return detail(products.findDetailedById(id).orElseThrow(this::productNotFound));
    }

    /** A product of the store's own. */
    public AdminProductDetail createProduct(ProductRequest request) {
        return createProduct(request, null);
    }

    /** seller: the open shop selling it (SellerCatalogService has locked and checked it), or null for the store. */
    AdminProductDetail createProduct(ProductRequest request, Seller seller) {
        Product product = new Product();
        product.setSeller(seller);
        apply(product, request);
        products.saveAndFlush(product);
        cache.invalidate();
        return detail(product);
    }

    public AdminProductDetail updateProduct(Long id, ProductRequest request) {
        // lock first (see ProductRepository.lockRow), so the stock read below is current and no sale lands meanwhile
        products.lockRow(id).orElseThrow(this::productNotFound);
        Product product = products.findDetailedById(id).orElseThrow(this::productNotFound);
        Seller seller = product.getSeller();
        if (seller != null && request.active() && sellers.lockIfOpen(seller.getId()).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "\"" + seller.getName()
                    + "\" is closed, so its products stay hidden until the shop is reinstated.");
        }
        return update(product, request);
    }

    /** product: locked (ProductRepository.lockRow) and checked by the caller. */
    AdminProductDetail update(Product product, ProductRequest request) {
        apply(product, request);
        products.flush(); // new colours and sizes get their ids, which the form needs for the next save
        cache.invalidate();
        return detail(product);
    }

    /**
     * Deletes the product. Orders keep their own copy of name, price and image, so order history is not
     * affected. review-service and wishlist-service are told to drop its reviews and saved entries. Use
     * "active = false" instead to hide a product but keep it (and its reviews) for later.
     */
    public void deleteProduct(Long id) {
        if (!products.existsById(id)) {
            throw productNotFound();
        }
        products.deleteById(id);
        deletions.record(id);
        cache.invalidate();
    }

    /** Stores the rating review-service computed. Nothing to do if the product was deleted meanwhile. */
    public void setRating(Long id, java.math.BigDecimal average, int count) {
        products.findById(id).ifPresent(product -> {
            java.math.BigDecimal current = product.getRatingAverage();
            boolean sameAverage = current == null ? average == null : average != null && current.compareTo(average) == 0;
            if (!sameAverage || product.getRatingCount() != count) {
                product.setRating(average, count);
                cache.invalidate();
            }
        });
    }

    /** requested: the low-stock threshold to use; null for the one the store's alerts use (LOW_STOCK_THRESHOLD). */
    @Transactional(readOnly = true)
    public InventorySummary inventory(Integer requested) {
        int threshold = requested == null ? lowStock.threshold() : Math.max(0, Math.min(requested, 1000));
        List<LowStockAlerts.LowItem> low = lowStock.lowItems(threshold);
        List<LowStockRow> lowest = low.stream().limit(10)
                .map(i -> new LowStockRow(i.productId(), i.name(), i.option(), i.stock())).toList();
        return new InventorySummary(products.count(), products.countByActiveTrue(),
                products.countByActiveTrueAndStock(0), low.size(), threshold, lowest);
    }

    // ---- banners ----

    @Transactional(readOnly = true)
    public List<AdminBannerView> listBanners() {
        return banners.findAllByOrderByPositionAscIdAsc().stream().map(AdminCatalogService::view).toList();
    }

    public AdminBannerView createBanner(BannerRequest request) {
        Banner banner = new Banner();
        apply(banner, request);
        banners.save(banner);
        cache.invalidate();
        return view(banner);
    }

    public AdminBannerView updateBanner(Long id, BannerRequest request) {
        Banner banner = banners.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Banner not found."));
        apply(banner, request);
        cache.invalidate();
        return view(banner);
    }

    public void deleteBanner(Long id) {
        if (!banners.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Banner not found.");
        }
        banners.deleteById(id);
        cache.invalidate();
    }

    // ---- helpers ----

    private void apply(Product product, ProductRequest r) {
        product.setName(r.name().trim());
        product.setDescription(r.description() == null || r.description().isBlank() ? null : r.description().trim());
        product.setBrand(brand(r));
        Department department = departments.findById(r.departmentId())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "The selected department no longer exists."));
        Category category = categories.findById(r.categoryId())
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "The selected category no longer exists."));
        if (!category.allows(department)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, category.getName() + " isn't a category of " + department.getName() + ".",
                    Map.of("categoryId", "Not in " + department.getName()));
        }
        product.setDepartment(department);
        product.setCategory(category);
        product.setPrice(r.price());
        product.setImages(r.images().stream().map(String::trim).toList());
        product.setActive(r.active());
        Seller seller = product.getSeller();
        if (seller != null && !seller.isSelling()) {
            // hidden while the shop isn't selling. On holiday the seller's form shows what they want on sale once
            // they are back; a suspended shop's products come back as they were (they can't be put on sale meanwhile).
            product.holdForShop(seller.isActive() ? r.active() : product.isPausedWithShop() || r.active());
        }
        applyVariants(product, r);
    }

    /**
     * Colours and sizes. Existing variants are matched by id, so their sales history and any stock held for
     * orders stay attached; variants left out are removed. With variants, the product's stock is their total.
     */
    private void applyVariants(Product product, ProductRequest r) {
        if (r.variants().isEmpty()) {
            product.getVariants().clear();
            product.setStock(r.stock());
            return;
        }
        Map<String, String> problems = new LinkedHashMap<>();
        Set<String> seen = new HashSet<>();
        boolean anyColor = false;
        boolean anySize = false;
        for (int i = 0; i < r.variants().size(); i++) {
            VariantRequest v = r.variants().get(i);
            String color = VariantNames.color(v.color());
            String size = VariantNames.size(v.size());
            anyColor |= color != null;
            anySize |= size != null;
            if (color == null && size == null) {
                problems.put("variants[" + i + "]", "Enter a colour, a size or both");
            } else if (!seen.add((color == null ? "" : color.toLowerCase(Locale.ROOT)) + "|"
                    + (size == null ? "" : size.toLowerCase(Locale.ROOT)))) {
                problems.put("variants[" + i + "]", "This colour and size is listed twice");
            }
        }
        // every row needs a colour if any row has one, and the same for sizes, so shoppers can always choose
        for (int i = 0; i < r.variants().size() && problems.isEmpty(); i++) {
            VariantRequest v = r.variants().get(i);
            if (anyColor && VariantNames.color(v.color()) == null) {
                problems.put("variants[" + i + "]", "Enter a colour, as the other rows have one");
            } else if (anySize && VariantNames.size(v.size()) == null) {
                problems.put("variants[" + i + "]", "Enter a size, as the other rows have one");
            }
        }
        if (!problems.isEmpty()) {
            problems.put("variants", problems.values().iterator().next());
            throw new ApiException(HttpStatus.BAD_REQUEST, "Check the sizes and colours.", problems);
        }

        Map<Long, ProductVariant> existing = new HashMap<>();
        product.getVariants().forEach(v -> existing.put(v.getId(), v));
        List<ProductVariant> next = new ArrayList<>();
        int total = 0;
        for (int i = 0; i < r.variants().size(); i++) {
            VariantRequest v = r.variants().get(i);
            ProductVariant variant = v.id() != null && existing.containsKey(v.id())
                    ? existing.get(v.id()) : new ProductVariant(product);
            variant.setColor(VariantNames.color(v.color()));
            variant.setSize(VariantNames.size(v.size()));
            variant.setStock(v.stock());
            variant.setPosition(i);
            next.add(variant);
            total = Math.addExact(total, v.stock());
        }
        product.getVariants().clear();
        product.getVariants().addAll(next);
        product.setStock(total);
    }

    private static void apply(Banner banner, BannerRequest r) {
        banner.setTitle(blankToNull(r.title()));
        banner.setSubtitle(blankToNull(r.subtitle()));
        banner.setImageUrl(r.imageUrl().trim());
        banner.setLinkUrl(blankToNull(r.linkUrl()));
        banner.setPosition(r.position());
        banner.setActive(r.active());
    }

    /**
     * The chosen brand, or the brand named in the request: an existing one of that name (any case), else a new one.
     * Sellers of all kinds of goods can so add their brand themselves; the admins can rename or merge brands later.
     */
    private Brand brand(ProductRequest r) {
        if (r.brandId() != null) {
            return brands.findById(r.brandId())
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "The selected brand no longer exists."));
        }
        String name = r.brandName() == null ? "" : r.brandName().strip().replaceAll("\\s+", " ");
        if (name.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose a brand, or type a new one.", Map.of("brandId", "Choose a brand"));
        }
        return brands.findByNameIgnoreCase(name).orElseGet(() -> {
            Brand brand = new Brand();
            brand.setName(name);
            brand.setSlug(Slugs.unique(name, brands::existsBySlug));
            Brand saved = brands.save(brand);
            log.info("Brand \"{}\" added with a product", name);
            return saved;
        });
    }

    /** A category's departments, when the request names them (null leaves them as they are). */
    private void applyDepartments(Taxonomy entity, TaxonomyRequest r) {
        if (!(entity instanceof Category category) || r.departmentIds() == null) {
            return;
        }
        Set<Long> wanted = new HashSet<>(r.departmentIds());
        List<Department> found = departments.findAllById(wanted);
        if (found.size() != wanted.size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "One of the departments no longer exists.");
        }
        category.setDepartments(new HashSet<>(found));
    }

    private static List<Long> departmentIds(Taxonomy t) {
        return t instanceof Category c ? c.getDepartments().stream().map(Department::getId).sorted().toList() : null;
    }

    private static void apply(Taxonomy entity, TaxonomyRequest r, TaxonomyRepository<? extends Taxonomy> repo) {
        String name = r.name().trim();
        if (!name.equals(entity.getName())) {
            entity.setName(name);
            String current = entity.getSlug();
            entity.setSlug(Slugs.unique(name, s -> !s.equals(current) && repo.existsBySlug(s)));
        }
        entity.setImageUrl(blankToNull(r.imageUrl()));
        entity.setFeatured(r.featured());
        entity.setPosition(r.position());
    }

    private static void ensureNameFree(TaxonomyRepository<? extends Taxonomy> repo, String name, Long ownId) {
        repo.findByNameIgnoreCase(name).filter(existing -> !existing.getId().equals(ownId)).ifPresent(existing -> {
            throw new ApiException(HttpStatus.CONFLICT, "\"" + existing.getName() + "\" already exists.");
        });
    }

    private Taxonomy save(Kind kind, Taxonomy entity) {
        Taxonomy saved = switch (kind) {
            case DEPARTMENT -> departments.save((Department) entity);
            case CATEGORY -> categories.save((Category) entity);
            case BRAND -> brands.save((Brand) entity);
        };
        cache.invalidate();
        return saved;
    }

    private TaxonomyRepository<? extends Taxonomy> repository(Kind kind) {
        return switch (kind) {
            case DEPARTMENT -> departments;
            case CATEGORY -> categories;
            case BRAND -> brands;
        };
    }

    private ToLongFunction<Long> usage(Kind kind) {
        return switch (kind) {
            case DEPARTMENT -> products::countByDepartmentId;
            case CATEGORY -> products::countByCategoryId;
            case BRAND -> products::countByBrandId;
        };
    }

    private static Supplier<Taxonomy> newInstance(Kind kind) {
        return switch (kind) {
            case DEPARTMENT -> Department::new;
            case CATEGORY -> Category::new;
            case BRAND -> Brand::new;
        };
    }

    private static ApiException notFound(Kind kind) {
        String label = kind.name().charAt(0) + kind.name().substring(1).toLowerCase(Locale.ROOT);
        return new ApiException(HttpStatus.NOT_FOUND, label + " not found.");
    }

    private ApiException productNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Product not found.");
    }

    private static TaxonomyView view(Taxonomy t, long count) {
        return new TaxonomyView(t.getId(), t.getName(), t.getSlug(), t.getImageUrl(), t.isFeatured(), t.getPosition(), count,
                t instanceof Category c ? SizeGuides.parse(c.getSizeGuide()) : null, departmentIds(t));
    }

    private static AdminBannerView view(Banner b) {
        return new AdminBannerView(b.getId(), b.getTitle(), b.getSubtitle(), b.getImageUrl(), b.getLinkUrl(),
                b.getPosition(), b.isActive());
    }

    static AdminProductRow row(Product p) {
        return new AdminProductRow(p.getId(), p.getName(), p.getBrand().getName(), p.getDepartment().getName(),
                p.getCategory().getName(), p.getPrice(), p.getStock(), p.getSoldCount(), p.isActive(),
                p.primaryImage(), p.getUpdatedAt(), p.getSeller() == null ? null : p.getSeller().getName());
    }

    AdminProductDetail detail(Product p) {
        return new AdminProductDetail(p.getId(), p.getName(), p.getDescription(), p.getBrand().getId(),
                p.getDepartment().getId(), p.getCategory().getId(), p.getPrice(), p.getStock(), p.getSoldCount(),
                p.isActive(), List.copyOf(p.getImages()), p.getCreatedAt(), p.getUpdatedAt(),
                p.getVariants().stream().map(v -> new AdminVariantView(v.getId(), v.getColor(), v.getSize(),
                        v.getStock(), v.getSoldCount())).toList(),
                p.getId() == null ? 0 : alerts.countByProductIdAndNotifiedAtIsNull(p.getId()),
                p.getSeller() == null ? null : new SellerView(p.getSeller().getId(), p.getSeller().getName(),
                        p.getSeller().getSlug(), p.getSeller().isActive(), p.isPausedWithShop(), p.getSeller().isOnHoliday()));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
