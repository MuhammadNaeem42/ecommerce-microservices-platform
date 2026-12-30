package com.dosh.ecommerce.financeservice.repository;

import com.dosh.ecommerce.financeservice.entity.CommissionRule;
import com.dosh.ecommerce.financeservice.entity.CommissionScope;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CommissionRuleRepository extends JpaRepository<CommissionRule, Long> {

    boolean existsByScope(CommissionScope scope);

    /** The rule for a category or shop that was in force at a moment. */
    Optional<CommissionRule> findFirstByScopeAndTargetIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
            CommissionScope scope, Long targetId, Instant at);

    /** The standard rate in force at a moment. */
    Optional<CommissionRule> findFirstByScopeAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
            CommissionScope scope, Instant at);

    List<CommissionRule> findAllByOrderByEffectiveFromAscIdAsc();

    List<CommissionRule> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);
}
