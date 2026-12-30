package com.dosh.ecommerce.financeservice.repository;

import com.dosh.ecommerce.financeservice.entity.SellerWallet;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface SellerWalletRepository extends JpaRepository<SellerWallet, Long> {

    /** Locks the shop's wallet until the transaction ends: its balance changes one at a time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from SellerWallet w where w.sellerId = :id")
    Optional<SellerWallet> lockById(@Param("id") Long id);
}
