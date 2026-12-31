package com.dosh.ecommerce.selleraccountservice.repository;

import com.dosh.ecommerce.selleraccountservice.entity.Shop;
import com.dosh.ecommerce.selleraccountservice.entity.ShopStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ShopRepository extends JpaRepository<Shop, Long>, JpaSpecificationExecutor<Shop> {

    Optional<Shop> findByOwnerUsername(String ownerUsername);

    Optional<Shop> findBySlug(String slug);

    boolean existsBySlug(String slug);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    boolean existsByNameIgnoreCase(String name);

    long countByStatus(ShopStatus status);

    /** Shops the outbox job still has to tell someone about. */
    @Query("""
            select s from Shop s where s.syncedRound < s.syncRound or s.pendingEmail is not null or s.adminEmailPending = true
               or s.pendingVerificationEmail is not null or s.verificationAdminPending = true
            order by s.updatedAt, s.id
            """)
    List<Shop> findOutstanding(Pageable pageable);

    /** Only if nothing changed since: otherwise the next run sends the newer state. */
    @Modifying
    @Transactional
    @Query("update Shop s set s.syncedRound = :round where s.id = :id and s.syncRound = :round")
    int markSynced(@Param("id") Long id, @Param("round") int round);

    @Modifying
    @Transactional
    @Query("update Shop s set s.pendingEmail = null where s.id = :id and s.emailRound = :round")
    int markEmailed(@Param("id") Long id, @Param("round") int round);

    @Modifying
    @Transactional
    @Query("update Shop s set s.adminEmailPending = false where s.id = :id and s.applicationRound = :round")
    int markAdminsEmailed(@Param("id") Long id, @Param("round") int round);

    @Modifying
    @Transactional
    @Query("update Shop s set s.pendingVerificationEmail = null where s.id = :id and s.verificationEmailRound = :round")
    int markVerificationEmailed(@Param("id") Long id, @Param("round") int round);

    @Modifying
    @Transactional
    @Query("update Shop s set s.verificationAdminPending = false where s.id = :id and s.verificationRound = :round")
    int markVerificationAdminsEmailed(@Param("id") Long id, @Param("round") int round);

    /** Shops whose holiday is over: back on that day or earlier. */
    List<Shop> findByOnHolidayTrueAndHolidayBackOnLessThanEqual(LocalDate today);
}
