package com.dosh.ecommerce.financeservice.service;

import com.dosh.ecommerce.financeservice.dto.FinanceDtos.CommissionView;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.RateView;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.RuleChange;
import com.dosh.ecommerce.financeservice.dto.FinanceDtos.SellerRates;
import com.dosh.ecommerce.financeservice.entity.CommissionRule;
import com.dosh.ecommerce.financeservice.entity.CommissionScope;
import com.dosh.ecommerce.financeservice.exception.ApiException;
import com.dosh.ecommerce.financeservice.repository.CommissionRuleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The store's commission: a standard rate, rates for some categories and rates agreed with some shops. A shop's
 * own rate wins, then its product's category, then the standard rate. Changes apply to orders placed from then on.
 */
@Service
public class CommissionService {

    private static final Logger log = LoggerFactory.getLogger(CommissionService.class);

    private final CommissionRuleRepository rules;
    private final int startingRateBp;

    public CommissionService(CommissionRuleRepository rules,
                             @Value("${finance.default-commission-percent:10}") BigDecimal startingPercent) {
        this.rules = rules;
        if (startingPercent.signum() < 0 || startingPercent.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalStateException("COMMISSION_PERCENT must be between 0 and 100");
        }
        this.startingRateBp = Money.basisPoints(startingPercent);
    }

    /** The first start sets the standard rate from COMMISSION_PERCENT, for every order (also older ones). */
    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void ensureStandardRate() {
        if (!rules.existsByScope(CommissionScope.DEFAULT)) {
            rules.save(new CommissionRule(CommissionScope.DEFAULT, null, null, startingRateBp, Instant.EPOCH, null));
            log.info("Standard commission set to {}%", Money.percent(startingRateBp));
        }
    }

    /** The rate (basis points) for an item of this shop in this category, in force when the order was placed. */
    public int rateFor(Long sellerId, Long categoryId, Instant placedAt) {
        Instant at = placedAt == null ? Instant.now() : placedAt;
        Integer shop = rules.findFirstByScopeAndTargetIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                CommissionScope.SELLER, sellerId, at).map(CommissionRule::getRateBp).orElse(null);
        if (shop != null) {
            return shop;
        }
        if (categoryId != null) {
            Integer category = rules.findFirstByScopeAndTargetIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(
                    CommissionScope.CATEGORY, categoryId, at).map(CommissionRule::getRateBp).orElse(null);
            if (category != null) {
                return category;
            }
        }
        return rules.findFirstByScopeAndEffectiveFromLessThanEqualOrderByEffectiveFromDescIdDesc(CommissionScope.DEFAULT, at)
                .map(CommissionRule::getRateBp).orElse(startingRateBp);
    }

    @Transactional(readOnly = true)
    public CommissionView current() {
        Map<String, CommissionRule> latest = latest();
        CommissionRule standard = latest.get(key(CommissionScope.DEFAULT, null));
        RateView standardView = standard == null
                ? new RateView(null, "Standard", Money.percent(startingRateBp), null)
                : new RateView(null, "Standard", Money.percent(standard.getRateBp()), since(standard));
        List<RuleChange> history = rules.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(0, 30)).stream()
                .map(r -> new RuleChange(r.getId(), r.getCreatedAt(), r.getScope().name(), r.getTargetId(),
                        name(r), Money.percent(r.getRateBp()), r.getCreatedBy()))
                .toList();
        return new CommissionView(standardView, active(latest, CommissionScope.CATEGORY), active(latest, CommissionScope.SELLER),
                history);
    }

    @Transactional(readOnly = true)
    public SellerRates forSeller(Long sellerId) {
        CommissionView all = current();
        BigDecimal own = all.sellers().stream().filter(r -> r.id().equals(sellerId)).map(RateView::rate).findFirst().orElse(null);
        return new SellerRates(all.standard().rate(), own, all.categories());
    }

    @Transactional
    public CommissionView set(CommissionScope scope, Long targetId, String name, BigDecimal rate, String actor) {
        CommissionRule previous = latest().get(key(scope, targetId));
        String label = name != null && !name.isBlank() ? name.strip()
                : previous != null && previous.getTargetName() != null ? previous.getTargetName() : null;
        rules.save(new CommissionRule(scope, scope == CommissionScope.DEFAULT ? null : targetId, label,
                Money.basisPoints(rate), Instant.now(), actor));
        log.info("Commission {} {} set to {}% by {}", scope, targetId == null ? "" : targetId, rate, actor);
        return current();
    }

    @Transactional
    public CommissionView remove(CommissionScope scope, Long targetId, String actor) {
        CommissionRule previous = latest().get(key(scope, targetId));
        if (previous == null || previous.getRateBp() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "There's no rate to remove.");
        }
        rules.save(new CommissionRule(scope, targetId, previous.getTargetName(), null, Instant.now(), actor));
        log.info("Commission {} {} removed by {}", scope, targetId, actor);
        return current();
    }

    /** The rule in force now for each standard / category / shop. */
    private Map<String, CommissionRule> latest() {
        Instant now = Instant.now();
        Map<String, CommissionRule> latest = new LinkedHashMap<>();
        for (CommissionRule r : rules.findAllByOrderByEffectiveFromAscIdAsc()) {
            if (!r.getEffectiveFrom().isAfter(now)) {
                latest.put(key(r.getScope(), r.getTargetId()), r);
            }
        }
        return latest;
    }

    private static List<RateView> active(Map<String, CommissionRule> latest, CommissionScope scope) {
        return latest.values().stream()
                .filter(r -> r.getScope() == scope && r.getRateBp() != null)
                .map(r -> new RateView(r.getTargetId(), name(r), Money.percent(r.getRateBp()), since(r)))
                .sorted(Comparator.comparing(RateView::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static String key(CommissionScope scope, Long targetId) {
        return scope + ":" + (scope == CommissionScope.DEFAULT ? "" : Objects.toString(targetId, ""));
    }

    private static Instant since(CommissionRule r) {
        return Instant.EPOCH.equals(r.getEffectiveFrom()) ? null : r.getEffectiveFrom();
    }

    private static String name(CommissionRule r) {
        if (r.getScope() == CommissionScope.DEFAULT) {
            return "Standard";
        }
        if (r.getTargetName() != null) {
            return r.getTargetName();
        }
        return (r.getScope() == CommissionScope.CATEGORY ? "Category #" : "Shop #") + r.getTargetId();
    }
}
