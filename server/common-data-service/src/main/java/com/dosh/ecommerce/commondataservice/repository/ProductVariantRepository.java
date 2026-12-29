package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.ProductVariant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductVariantRepository extends JpaRepository<ProductVariant, Long> {

    boolean existsByProductId(Long productId);

    /** Colours/sizes of the store's own products on sale that are down to the threshold or below, with their product. */
    @Query("select v from ProductVariant v join fetch v.product p where p.active = true and p.seller is null and v.stock <= :threshold")
    List<ProductVariant> findLow(@Param("threshold") int threshold);

    Optional<ProductVariant> findByIdAndProductId(Long id, Long productId);

    /** Takes stock from a variant of the given product only when enough is left; returns 0 otherwise. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update ProductVariant v set v.stock = v.stock - :quantity, v.soldCount = v.soldCount + :quantity
            where v.id = :id and v.product.id = :productId and v.stock >= :quantity
            """)
    int takeStock(@Param("id") Long id, @Param("productId") Long productId, @Param("quantity") int quantity);

    /** Gives stock back to a variant (nothing happens if the admin deleted it meanwhile). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update ProductVariant v set v.stock = v.stock + :quantity,
                v.soldCount = case when v.soldCount >= :quantity then v.soldCount - :quantity else 0 end
            where v.id = :id
            """)
    int returnStock(@Param("id") Long id, @Param("quantity") int quantity);
}
