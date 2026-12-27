package com.ujjaval.ecommerce.paymentservice.repository;

import com.ujjaval.ecommerce.paymentservice.entity.DiscountCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DiscountCodeRepository extends JpaRepository<DiscountCode, Long> {

    Optional<DiscountCode> findByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByCode(String code);

    List<DiscountCode> findAllByOrderByCreatedAtDesc();
}
