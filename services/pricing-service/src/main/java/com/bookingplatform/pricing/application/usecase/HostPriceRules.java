package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.pricing.domain.exception.InvalidRuleException;
import com.bookingplatform.pricing.domain.exception.RatePlanNotFoundException;
import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import com.bookingplatform.pricing.domain.port.PriceRuleRepository;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Việc của HOST: thêm, xem, xóa quy tắc giá của một rate plan. Kiểm tra quyền
 * sở hữu và "hình dạng" từng loại quy tắc.
 */
@Service
public class HostPriceRules {
    private static final int MIN_ADJUST_BP = -9_999;
    private static final int MAX_ADJUST_BP = 1_000_000;

    private final PriceRuleRepository rules;
    private final RatePlanAccess access;
    private final Clock clock;

    public HostPriceRules(PriceRuleRepository rules, RatePlanAccess access, Clock clock) {
        this.rules = rules;
        this.access = access;
        this.clock = clock;
    }

    @Transactional
    public PriceRuleDefinition add(UUID hostId, UUID ratePlanId, RuleType type, int priority, int percentBasisPoints,
            Integer minNights, LocalDate validFrom, LocalDate validTo) {
        access.loadOwned(hostId, ratePlanId);
        validate(type, priority, percentBasisPoints, minNights, validFrom, validTo);
        return rules.insert(new PriceRuleDefinition(UUID.randomUUID(), ratePlanId, type, priority, percentBasisPoints,
                minNights, validFrom, validTo, clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<PriceRuleDefinition> list(UUID hostId, UUID ratePlanId) {
        access.loadOwned(hostId, ratePlanId);
        return rules.findByRatePlan(ratePlanId);
    }

    /**
     * Quy tắc phải thuộc ĐÚNG rate plan trong đường dẫn: không xóa nhầm quy tắc của
     * rate plan khác bằng cách đổi id.
     */
    @Transactional
    public void delete(UUID hostId, UUID ratePlanId, UUID ruleId) {
        access.loadOwned(hostId, ratePlanId);
        PriceRuleDefinition rule = rules.findById(ruleId)
                .filter(r -> r.ratePlanId().equals(ratePlanId))
                .orElseThrow(RatePlanNotFoundException::new);
        rules.delete(rule.id());
    }

    private void validate(RuleType type, int priority, int percentBasisPoints, Integer minNights,
            LocalDate validFrom, LocalDate validTo) {
        if (priority < 0 || priority > 1000) {
            throw new InvalidRuleException("Priority must be between 0 and 1000 (lower numbers run first)");
        }
        switch (type) {
            case WEEKEND -> {
                requireAdjustRange(percentBasisPoints);
                if (minNights != null || validFrom != null || validTo != null) {
                    throw new InvalidRuleException("WEEKEND rules must not set minNights, validFrom, or validTo");
                }
            }
            case SEASON -> {
                requireAdjustRange(percentBasisPoints);
                if (validFrom == null || validTo == null) {
                    throw new InvalidRuleException("SEASON rules require both validFrom and validTo");
                }
                if (validTo.isBefore(validFrom)) {
                    throw new InvalidRuleException("validTo must not be before validFrom");
                }
                if (minNights != null) {
                    throw new InvalidRuleException("SEASON rules must not set minNights");
                }
            }
            case LONG_STAY -> {
                if (minNights == null || minNights < 2 || minNights > 30) {
                    throw new InvalidRuleException("LONG_STAY rules require minNights between 2 and 30");
                }
                if (percentBasisPoints < 1 || percentBasisPoints > 9_999) {
                    throw new InvalidRuleException(
                            "LONG_STAY discount must be between 1 and 9999 basis points (0.01% to 99.99%)");
                }
                if (validFrom != null || validTo != null) {
                    throw new InvalidRuleException("LONG_STAY rules must not set validFrom or validTo");
                }
            }
        }
    }

    private void requireAdjustRange(int percentBasisPoints) {
        if (percentBasisPoints < MIN_ADJUST_BP || percentBasisPoints > MAX_ADJUST_BP) {
            throw new InvalidRuleException(
                    "Adjustment must be between -9999 and 1000000 basis points (-99.99% to +10000%)");
        }
    }
}
