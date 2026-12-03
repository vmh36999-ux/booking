package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;

/**
 * Mùa cao điểm (hoặc thấp điểm): áp cho các đêm từ "from" đến "to", TÍNH CẢ HAI
 * ĐẦU.
 * Các mùa chồng lấn nhau thì quy tắc ưu tiên cao nhất (priority nhỏ nhất)
 * thắng, những mùa khác bị bỏ qua.
 */
public final class SeasonRule implements PriceRule {

    public static final String GROUP = "SEASON";

    private final int priority;
    private final int basisPoints;
    private final LocalDate from;
    private final LocalDate to;

    public SeasonRule(int priority, int basisPoints, LocalDate from, LocalDate to) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("Mùa phải kết thúc không trước ngày bắt đầu");
        }
        this.priority = priority;
        this.basisPoints = basisPoints;
        this.from = from;
        this.to = to;
    }

    @Override
    public RuleType type() {
        return RuleType.SEASON;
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
    public String exclusiveGroup() {
        return GROUP;
    }

    @Override
    public boolean appliesTo(StayContext stay, LocalDate night) {
        return !night.isBefore(from) && !night.isAfter(to);
    }

    @Override
    public long apply(long currentAmountMinor) {
        return Money.adjust(currentAmountMinor, basisPoints);
    }
}
