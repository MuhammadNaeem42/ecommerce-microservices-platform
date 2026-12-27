package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.ProductDeletion;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductDeletionRepository extends JpaRepository<ProductDeletion, Long> {

    List<ProductDeletion> findAllByOrderByDeletedAtAsc(Pageable page);
}
