package com.dosh.ecommerce.authenticationservice.dao;

import com.dosh.ecommerce.authenticationservice.entity.UserAddress;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserAddressRepository extends JpaRepository<UserAddress, Long> {

    /** The default first, then newest first. */
    @Query("select a from UserAddress a where a.userId = :userId order by a.defaultAddress desc, a.id desc")
    List<UserAddress> findForUser(@Param("userId") int userId);

    Optional<UserAddress> findByIdAndUserId(Long id, int userId);

    long countByUserId(int userId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update UserAddress a set a.defaultAddress = false where a.userId = :userId and a.id <> :keepId and a.defaultAddress = true")
    int clearOtherDefaults(@Param("userId") int userId, @Param("keepId") Long keepId);
}
