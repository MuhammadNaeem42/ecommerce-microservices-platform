package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.Product;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    @EntityGraph(attributePaths = {"brand", "department", "category", "images", "seller"})
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"brand", "images"})
    List<Product> findByIdIn(Collection<Long> ids);

    @EntityGraph(attributePaths = {"brand", "department", "category", "images"})
    @Query("select p from Product p where p.id in :ids")
    List<Product> findWithTaxonomyByIdIn(@Param("ids") Collection<Long> ids);

    /** Products for sale that share a category or brand with what the shopper looked at; best sellers first. */
    @EntityGraph(attributePaths = {"brand", "department", "category", "images"})
    @Query("""
            select p from Product p
            where p.active = true and p.stock > 0 and p.id not in :excluded
              and (p.category.id in :categories or p.brand.id in :brands)
            order by p.soldCount desc, p.createdAt desc, p.id desc
            """)
    List<Product> findSimilarCandidates(@Param("categories") Collection<Long> categories,
                                        @Param("brands") Collection<Long> brands,
                                        @Param("excluded") Collection<Long> excluded, Pageable pageable);

    @EntityGraph(attributePaths = {"brand", "images"})
    List<Product> findByActiveTrueOrderByCreatedAtDescIdDesc(Pageable pageable);

    @EntityGraph(attributePaths = {"brand", "images"})
    List<Product> findByActiveTrueAndSoldCountGreaterThanOrderBySoldCountDescIdDesc(int minSold, Pageable pageable);


    long countByBrandId(Long brandId);

    long countByDepartmentId(Long departmentId);

    long countByCategoryId(Long categoryId);

    long countByActiveTrue();

    long countByActiveTrueAndStock(int stock);

    /**
     * The store's own products sold as one item (no colours or sizes) that are on sale and down to the threshold
     * or below. Marketplace sellers look after their own stock.
     */
    @Query("select p from Product p where p.active = true and p.stock <= :threshold and p.variants is empty and p.seller is null")
    List<Product> findLowWithoutVariants(@Param("threshold") int threshold);

    /** Hides the shop's products on sale, marking them to come back when the shop reopens. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Product p set p.active = false, p.pausedWithShop = true, p.updatedAt = :now
            where p.seller.id = :sellerId and p.active = true
            """)
    int pauseForSeller(@Param("sellerId") Long sellerId, @Param("now") java.time.Instant now);

    /** Shows again the products hidden when the shop was suspended (not those its seller hid). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Product p set p.active = true, p.pausedWithShop = null, p.updatedAt = :now
            where p.seller.id = :sellerId and p.pausedWithShop = true
            """)
    int resumeForSeller(@Param("sellerId") Long sellerId, @Param("now") java.time.Instant now);

    long countBySellerId(Long sellerId);

    long countBySellerIdAndActiveTrue(Long sellerId);

    long countBySellerIdAndActiveTrueAndStock(Long sellerId, int stock);

    long countBySellerIdAndActiveTrueAndStockLessThanEqual(Long sellerId, int stock);

    @Query("select coalesce(sum(p.soldCount), 0) from Product p where p.seller.id = :sellerId")
    long unitsSoldBySeller(@Param("sellerId") Long sellerId);

    /** Takes stock only when enough is left; returns 0 otherwise. Safe under concurrent checkouts. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Product p set p.stock = p.stock - :quantity, p.soldCount = p.soldCount + :quantity
            where p.id = :id and p.stock >= :quantity
            """)
    int takeStock(@Param("id") Long id, @Param("quantity") int quantity);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Product p set p.stock = p.stock + :quantity,
                p.soldCount = case when p.soldCount >= :quantity then p.soldCount - :quantity else 0 end
            where p.id = :id
            """)
    int returnStock(@Param("id") Long id, @Param("quantity") int quantity);

    /**
     * Locks the product's row until the transaction ends. Stock changes lock a product's row before its variants'
     * rows (variants in id order, products in id order), so checkouts, cancellations and admin edits never deadlock.
     */
    @Query(value = "select id from catalog_product where id = :id for update", nativeQuery = true)
    Optional<Long> lockRow(@Param("id") Long id);

    /** Takes back a sale without returning stock (the variant it came from was deleted). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Product p set p.soldCount = case when p.soldCount >= :quantity then p.soldCount - :quantity else 0 end
            where p.id = :id
            """)
    int unsell(@Param("id") Long id, @Param("quantity") int quantity);

    /** [departmentId, id, name, slug, count] for active products, grouped by department and category. */
    @Query("""
            select d.id, c.id, c.name, c.slug, count(p) from Product p join p.department d join p.category c
            where p.active = true group by d.id, c.id, c.name, c.slug order by count(p) desc, c.name
            """)
    List<Object[]> countCategoriesByDepartment();

    /** [departmentId, id, name, slug, count] for active products, grouped by department and brand. */
    @Query("""
            select d.id, b.id, b.name, b.slug, count(p) from Product p join p.department d join p.brand b
            where p.active = true group by d.id, b.id, b.name, b.slug order by count(p) desc, b.name
            """)
    List<Object[]> countBrandsByDepartment();

    @Query("select p.name from Product p where p.active = true order by p.soldCount desc, p.createdAt desc")
    List<String> activeProductNames(Pageable pageable);
}
