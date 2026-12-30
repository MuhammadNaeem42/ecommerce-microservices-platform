package com.dosh.ecommerce.financeservice.repository;

import com.dosh.ecommerce.financeservice.entity.PayoutAccount;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PayoutAccountRepository extends JpaRepository<PayoutAccount, Long> {
}
