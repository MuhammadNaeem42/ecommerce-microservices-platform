package com.ujjaval.ecommerce.authenticationservice.dao;

import com.ujjaval.ecommerce.authenticationservice.entity.Role;
import com.ujjaval.ecommerce.authenticationservice.entity.UserInfo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserInfoRepository extends JpaRepository<UserInfo, Integer> {

    Optional<UserInfo> findByUsername(String username);

    Optional<UserInfo> findByEmail(String email);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    List<UserInfo> findByEmailIn(Collection<String> emails);

    @Query("""
            select u from UserInfo u
            where (:q = '' or lower(u.username) like concat('%', :q, '%')
                   or lower(u.email) like concat('%', :q, '%')
                   or lower(concat(coalesce(u.firstName, ''), ' ', coalesce(u.lastName, ''))) like concat('%', :q, '%'))
              and (:role is null or u.role = :role)
              and (:disabled is null or u.disabled = :disabled)
            """)
    Page<UserInfo> search(@Param("q") String q, @Param("role") Role role, @Param("disabled") Boolean disabled,
                          Pageable pageable);

    long countByRole(Role role);

    long countByDisabledTrue();

    long countByCreatedAtAfter(Instant since);

    @Modifying
    @Query("update UserInfo u set u.role = :role where u.role is null")
    int assignDefaultRole(@Param("role") Role role);
}
