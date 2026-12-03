package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;

/**
 * Giảm giá khi ở từ "minNights" đêm trở lên: giảm cho MỌI đêm của kỳ lưu trú.
 * Nhiều mức giảm cùng khớp (ví dụ 3 đêm giảm 5%, 7 đêm giảm 10%) thì quy tắc ưu
 * tiên cao nhất thắng:
 * host nên đặt mức giảm lớn hơn ở số ưu tiên nhỏ hơn.
 */
public final class LongStayDiscountRule implements PriceRule {

    public static final String GROUP = "LONG_STAY";

    private final int priority;
    private final int discountBasisPoints;
    private final int minNights;

    public LongStayDiscountRule(int priority, int discountBasisPoints, int minNights) {
        if (discountBasisPoints <= 0 || discountBasisPoints >= Money.BASIS) {
            throw new IllegalArgumentException("Mức giảm phải lớn hơn 0 và nhỏ hơn 100%");
        }
        this.priority = priority;
        this.discountBasisPoints = discountBasisPoints;
        this.minNights = minNights;
    }

    @Override
    public RuleType type() {
        return RuleType.LONG_STAY;
    }

    @Override
    public int priority() {
        return priority;
    }

    /** Có dấu âm vì là giảm giá. */
    @Override
    public int percentBasisPoints() {
        return -discountBasisPoints;
    }

    @Override
    public String exclusiveGroup() {
        return GROUP;
    }

    @Override
    public boolean appliesTo(StayContext stay, LocalDate night) {
        return stay.nights() >= minNights;
    }

    @Override
    public long apply(long currentAmountMinor) {
        return Money.adjust(currentAmountMinor, -discountBasisPoints);
    }
}
