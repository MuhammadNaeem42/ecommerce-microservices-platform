package com.ujjaval.ecommerce.selleraccountservice.dao.sql;

import com.ujjaval.ecommerce.selleraccountservice.entity.sql.SellerInfo;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SellerInfoRepository extends JpaRepository<SellerInfo, Integer> {

    Optional<SellerInfo> findByUsername(String username);
}
