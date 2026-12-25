package com.ujjaval.ecommerce.paymentservice.dao;

import com.ujjaval.ecommerce.paymentservice.entity.CustomerOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerOrderRepository extends JpaRepository<CustomerOrder, Long> {

    Optional<CustomerOrder> findByPaymentIntentId(String paymentIntentId);

    List<CustomerOrder> findByUsernameOrderByCreatedAtDesc(String username);
}
