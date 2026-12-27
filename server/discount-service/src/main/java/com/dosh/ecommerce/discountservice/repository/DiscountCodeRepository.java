package com.dosh.ecommerce.discountservice.repository;

import com.dosh.ecommerce.discountservice.entity.DiscountCode;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface DiscountCodeRepository extends JpaRepository<DiscountCode, Long> {

    Optional<DiscountCode> findByCode(String code);

    /** Locks the code's row, so two orders cannot both take its last use. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from DiscountCode d where d.code = :code")
    Optional<DiscountCode> lockByCode(@Param("code") String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByCode(String code);

    List<DiscountCode> findAllByOrderByCreatedAtDesc();
}
