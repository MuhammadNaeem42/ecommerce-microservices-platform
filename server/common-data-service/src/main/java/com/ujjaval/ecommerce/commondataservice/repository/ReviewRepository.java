package com.ujjaval.ecommerce.commondataservice.repository;

import com.ujjaval.ecommerce.commondataservice.entity.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, Long>, JpaSpecificationExecutor<Review> {

    Page<Review> findByProductIdAndHiddenFalse(Long productId, Pageable pageable);

    Optional<Review> findByProductIdAndUsername(Long productId, String username);

    /** [rating, count] of the visible reviews of a product. */
    @Query("select r.rating, count(r) from Review r where r.product.id = :id and r.hidden = false group by r.rating")
    List<Object[]> countByRating(@Param("id") Long productId);

    @Modifying
    @Query("delete from Review r where r.product.id = :id")
    void deleteByProduct(@Param("id") Long productId);
}
