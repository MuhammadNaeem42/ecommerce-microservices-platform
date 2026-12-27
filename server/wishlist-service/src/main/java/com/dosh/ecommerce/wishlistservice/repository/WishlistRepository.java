package com.dosh.ecommerce.wishlistservice.repository;

import com.dosh.ecommerce.wishlistservice.entity.WishlistItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface WishlistRepository extends JpaRepository<WishlistItem, Long> {

    List<WishlistItem> findByUsernameOrderByCreatedAtDescIdDesc(String username);

    Optional<WishlistItem> findByUsernameAndProductId(String username, Long productId);

    long countByUsername(String username);

    @Modifying
    @Query("delete from WishlistItem w where w.productId = :productId")
    int deleteByProduct(@Param("productId") Long productId);
}
