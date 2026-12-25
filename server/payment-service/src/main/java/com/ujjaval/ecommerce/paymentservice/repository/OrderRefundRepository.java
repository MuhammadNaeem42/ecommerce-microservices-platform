package com.ujjaval.ecommerce.paymentservice.repository;

import com.ujjaval.ecommerce.paymentservice.entity.OrderRefund;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderRefundRepository extends JpaRepository<OrderRefund, Long> {

    List<OrderRefund> findByOrderIdOrderByIdAsc(Long orderId);
}
