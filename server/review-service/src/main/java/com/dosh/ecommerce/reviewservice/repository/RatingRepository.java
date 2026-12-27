package com.dosh.ecommerce.reviewservice.repository;

import com.dosh.ecommerce.reviewservice.entity.ProductRating;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RatingRepository extends JpaRepository<ProductRating, Long> {

    List<ProductRating> findBySentToCatalogFalseOrderByUpdatedAtAsc(Pageable page);
}
