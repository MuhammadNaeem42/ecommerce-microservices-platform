package com.dosh.ecommerce.financeservice.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/**
 * One change to a commission rate. Rules are never edited: a change adds a row that applies from then on, so an
 * order keeps the rate in force when it was placed. rateBp is in basis points (1000 = 10%); null removes the rule.
 */
@Entity
@Table(name = "finance_commission_rule", indexes = @Index(columnList = "scope, targetId, effectiveFrom"))
public class CommissionRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private CommissionScope scope;

    /** The category's or the shop's id; null for the standard rate. */
    private Long targetId;

    @Column(length = 100)
    private String targetName;

    private Integer rateBp;

    @Column(nullable = false)
    private Instant effectiveFrom;

    @Column(length = 100)
    private String createdBy;

    @Column(nullable = false)
    private Instant createdAt;

    protected CommissionRule() {
    }

    public CommissionRule(CommissionScope scope, Long targetId, String targetName, Integer rateBp, Instant effectiveFrom,
                          String createdBy) {
        this.scope = scope;
        this.targetId = targetId;
        this.targetName = targetName;
        this.rateBp = rateBp;
        this.effectiveFrom = effectiveFrom;
        this.createdBy = createdBy;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public CommissionScope getScope() { return scope; }
    public Long getTargetId() { return targetId; }
    public String getTargetName() { return targetName; }
    public Integer getRateBp() { return rateBp; }
    public Instant getEffectiveFrom() { return effectiveFrom; }
    public String getCreatedBy() { return createdBy; }
    public Instant getCreatedAt() { return createdAt; }
}
