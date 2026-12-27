package com.ujjaval.ecommerce.commondataservice.repository;

import com.ujjaval.ecommerce.commondataservice.entity.WishlistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WishlistRepository extends JpaRepository<WishlistItem, Long> {

    /** The customer's saved products that are still for sale, newest first, with what a product card needs. */
    @Query("""
            select w from WishlistItem w join fetch w.product p join fetch p.brand
            where w.username = :username and p.active = true
            order by w.createdAt desc, w.id desc
            """)
    List<WishlistItem> findVisible(@Param("username") String username);

    Optional<WishlistItem> findByUsernameAndProductId(String username, Long productId);

    long countByUsername(String username);

    @Modifying
    @Query("delete from WishlistItem w where w.product.id = :id")
    void deleteByProduct(@Param("id") Long productId);
}
