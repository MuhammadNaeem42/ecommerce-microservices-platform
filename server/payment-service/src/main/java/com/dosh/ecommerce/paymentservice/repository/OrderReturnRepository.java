package com.dosh.ecommerce.paymentservice.repository;

import com.dosh.ecommerce.paymentservice.entity.OrderReturn;
import com.dosh.ecommerce.paymentservice.entity.RestockStatus;
import com.dosh.ecommerce.paymentservice.entity.ReturnStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {

    List<OrderReturn> findByOrderIdOrderByIdDesc(Long orderId);

    @Query("""
            select r from OrderReturn r join r.order o
            where (:status is null or r.status = :status)
              and (:orderId is null or o.id = :orderId)
              and (:q = '' or lower(o.customerEmail) like concat('%', :q, '%')
                   or lower(concat(o.firstName, ' ', o.lastName)) like concat('%', :q, '%')
                   or lower(r.username) like concat('%', :q, '%'))
            """)
    Page<OrderReturn> search(@Param("status") ReturnStatus status, @Param("orderId") Long orderId,
                             @Param("q") String q, Pageable pageable);

    long countByStatus(ReturnStatus status);

    @Query("select r.id from OrderReturn r where r.restock = :restock order by r.id")
    List<Long> findIdsByRestock(@Param("restock") RestockStatus restock, Pageable pageable);

    @Query("select r.id from OrderReturn r where r.emailPending = true order by r.id")
    List<Long> findIdsAwaitingEmail(Pageable pageable);
}
