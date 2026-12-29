package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.Seller;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SellerRepository extends JpaRepository<Seller, Long> {

    Optional<Seller> findByOwnerUsername(String ownerUsername);

    /**
     * Locks the owner's shop row until the transaction ends, so a suspension (which updates this row, then hides
     * the shop's products) can't slip in between checking that the shop is open and saving a product.
     */
    @Query(value = "select id from catalog_seller where owner_username = :username for update", nativeQuery = true)
    Optional<Long> lockByOwner(@Param("username") String username);

    /** The shop's id if it is open now, locking its row as above (a plain read could see an older state). */
    @Query(value = "select id from catalog_seller where id = :id and active = true for update", nativeQuery = true)
    Optional<Long> lockIfOpen(@Param("id") Long id);
}
