package com.dosh.ecommerce.discountservice.repository;

import com.dosh.ecommerce.discountservice.entity.Redemption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RedemptionRepository extends JpaRepository<Redemption, Long> {

    Optional<Redemption> findByOrderRef(String orderRef);

    /**
     * Uses of a code that count: confirmed ones, and holds that have not run out. With an email or username, only
     * that customer's uses count.
     */
    @Query("""
            select count(r) from Redemption r
            where r.code = :code
              and (r.status = com.dosh.ecommerce.discountservice.entity.RedemptionStatus.CONFIRMED
                   or (r.status = com.dosh.ecommerce.discountservice.entity.RedemptionStatus.HELD and r.holdUntil > :now))
              and ((:email is null and :username is null) or r.email = :email or r.username = :username)
            """)
    long countUses(@Param("code") String code, @Param("now") Instant now, @Param("email") String email,
                   @Param("username") String username);

    /** [code, uses] for the admin list. */
    @Query("""
            select r.code, count(r) from Redemption r
            where r.code in :codes
              and (r.status = com.dosh.ecommerce.discountservice.entity.RedemptionStatus.CONFIRMED
                   or (r.status = com.dosh.ecommerce.discountservice.entity.RedemptionStatus.HELD and r.holdUntil > :now))
            group by r.code
            """)
    List<Object[]> usesByCode(@Param("codes") Collection<String> codes, @Param("now") Instant now);
}
