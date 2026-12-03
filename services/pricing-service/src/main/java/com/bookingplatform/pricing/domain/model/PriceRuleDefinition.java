package com.bookingplatform.pricing.domain.model;

import com.bookingplatform.pricing.domain.pricing.LongStayDiscountRule;
import com.bookingplatform.pricing.domain.pricing.PriceRule;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import com.bookingplatform.pricing.domain.pricing.SeasonRule;
import com.bookingplatform.pricing.domain.pricing.WeekendSurchargeRule;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Một quy tắc giá như được LƯU trong database. toRule() biến nó thành đối tượng
 * quy tắc thật để bộ tính giá dùng.
 * Với LONG_STAY, percentBasisPoints là mức GIẢM (số dương). Với WEEKEND và
 * SEASON, là mức điều chỉnh có dấu.
 */
public record PriceRuleDefinition(
        UUID id,
        UUID ratePlanId,
        RuleType type,
        int priority,
        int percentBasisPoints,
        Integer minNights,
        LocalDate validFrom,
        LocalDate validTo,
        Instant createdAt) {

    public PriceRule toRule() {
        return switch (type) {
            case WEEKEND -> new WeekendSurchargeRule(priority, percentBasisPoints);
            case SEASON -> new SeasonRule(priority, percentBasisPoints, validFrom, validTo);
            case LONG_STAY -> new LongStayDiscountRule(priority, percentBasisPoints, minNights);
        };
    }
}
