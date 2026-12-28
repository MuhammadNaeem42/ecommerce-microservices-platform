package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.StockReturn;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StockReturnRepository extends JpaRepository<StockReturn, Long> {

    boolean existsByReturnRef(String returnRef);

    List<StockReturn> findByOrderRef(String orderRef);
}
