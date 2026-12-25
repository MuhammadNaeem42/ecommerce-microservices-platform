package com.ujjaval.ecommerce.commondataservice.repository;

import com.ujjaval.ecommerce.commondataservice.entity.Taxonomy;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.NoRepositoryBean;

import java.util.List;
import java.util.Optional;

@NoRepositoryBean
public interface TaxonomyRepository<T extends Taxonomy> extends JpaRepository<T, Long> {

    Optional<T> findBySlug(String slug);

    boolean existsBySlug(String slug);

    Optional<T> findByNameIgnoreCase(String name);

    List<T> findAllByOrderByPositionAscNameAsc();

    List<T> findByFeaturedTrueOrderByPositionAscNameAsc();
}
