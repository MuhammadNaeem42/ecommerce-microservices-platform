package com.ujjaval.ecommerce.commondataservice.repository;

import com.ujjaval.ecommerce.commondataservice.entity.StockReservation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface StockReservationRepository extends JpaRepository<StockReservation, Long> {

    Optional<StockReservation> findByOrderRef(String orderRef);

    /** Row lock, so two concurrent releases of the same order cannot both return the stock. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from StockReservation r where r.orderRef = :orderRef")
    Optional<StockReservation> lockByOrderRef(@Param("orderRef") String orderRef);
}
