package com.dosh.ecommerce.notificationservice.repository;

import com.dosh.ecommerce.notificationservice.entity.EmailMessage;
import com.dosh.ecommerce.notificationservice.entity.EmailStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface EmailMessageRepository extends JpaRepository<EmailMessage, Long> {

    Optional<EmailMessage> findByDedupeKey(String dedupeKey);

    @Query("""
            select m.id from EmailMessage m
            where m.status = com.dosh.ecommerce.notificationservice.entity.EmailStatus.PENDING and m.nextAttemptAt <= :now
            order by m.nextAttemptAt, m.id
            """)
    List<Long> findDueIds(@Param("now") Instant now, Pageable pageable);

    @Query("""
            select m from EmailMessage m
            where (:status is null or m.status = :status)
              and (:q = '' or lower(m.recipient) like concat('%', :q, '%') or m.reference = :q
                   or lower(m.subject) like concat('%', :q, '%'))
            """)
    Page<EmailMessage> search(@Param("status") EmailStatus status, @Param("q") String q, Pageable pageable);

    long countByStatus(EmailStatus status);
}
