package com.dosh.ecommerce.reviewservice.repository;

import com.dosh.ecommerce.reviewservice.entity.ProductReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<ProductReview, Long>, JpaSpecificationExecutor<ProductReview> {

    Page<ProductReview> findByProductIdAndHiddenFalse(Long productId, Pageable pageable);

    Optional<ProductReview> findByProductIdAndUsername(Long productId, String username);

    List<ProductReview> findByUsernameAndProductIdIn(String username, Collection<Long> productIds);

    /** [rating, count] of the visible reviews of a product. */
    @Query("select r.rating, count(r) from ProductReview r where r.productId = :id and r.hidden = false group by r.rating")
    List<Object[]> countByRating(@Param("id") Long productId);

    @Modifying
    @Query("delete from ProductReview r where r.productId = :id")
    int deleteByProduct(@Param("id") Long productId);
}
