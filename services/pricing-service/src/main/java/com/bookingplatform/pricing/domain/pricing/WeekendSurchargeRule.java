package com.bookingplatform.pricing.domain.pricing;

import java.time.DayOfWeek;
import java.time.LocalDate;

/**
 * Phụ thu cuối tuần: áp cho đêm thứ Sáu và đêm thứ Bảy. Cộng dồn được với các
 * quy tắc khác.
 */
public final class WeekendSurchargeRule implements PriceRule {

    private final int priority;
    private final int basisPoints;

    public WeekendSurchargeRule(int priority, int basisPoints) {
        this.priority = priority;
        this.basisPoints = basisPoints;
    }

    @Override
    public RuleType type() {
        return RuleType.WEEKEND;
    }

    @Override
    public int priority() {
        return priority;
    }

    @Override
    public int percentBasisPoints() {
        return basisPoints;
    }

    @Override
    public boolean appliesTo(StayContext stay, LocalDate night) {
        DayOfWeek day = night.getDayOfWeek();
        return day == DayOfWeek.FRIDAY || day == DayOfWeek.SATURDAY;
    }

    @Override
    public long apply(long currentAmountMinor) {
        return Money.adjust(currentAmountMinor, basisPoints);
    }
}
