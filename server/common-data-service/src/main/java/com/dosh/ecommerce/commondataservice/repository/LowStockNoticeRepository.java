package com.dosh.ecommerce.commondataservice.repository;

import com.dosh.ecommerce.commondataservice.entity.LowStockNotice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LowStockNoticeRepository extends JpaRepository<LowStockNotice, Long> {
}
