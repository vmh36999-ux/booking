package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.pricing.domain.pricing.LongStayDiscountRule;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import com.bookingplatform.pricing.domain.pricing.StayContext;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class LongStayDiscountRuleTest {

    private final LocalDate checkIn = LocalDate.of(2026, 12, 14);

    private StayContext stayOf(int nights) {
        return new StayContext(checkIn, checkIn.plusDays(nights));
    }

    @Test
    void appliesWhenTheStayReachesTheMinimumNights() {
        LongStayDiscountRule rule = new LongStayDiscountRule(30, 1000, 7);

        assertThat(rule.appliesTo(stayOf(6), checkIn)).as("6 đêm chưa đủ").isFalse();
        assertThat(rule.appliesTo(stayOf(7), checkIn)).as("đủ 7 đêm").isTrue();
        assertThat(rule.appliesTo(stayOf(10), checkIn.plusDays(9))).as("nhiều hơn mức tối thiểu").isTrue();
    }

    @Test
    void takesThePercentageOff() {
        assertThat(new LongStayDiscountRule(30, 1000, 7).apply(1_000_000)).isEqualTo(900_000);
    }

    @Test
    void reportsItsAdjustmentAsNegativeBecauseItIsADiscount() {
        LongStayDiscountRule rule = new LongStayDiscountRule(30, 1000, 7);

        assertThat(rule.type()).isEqualTo(RuleType.LONG_STAY);
        assertThat(rule.percentBasisPoints()).isEqualTo(-1000);
    }

    @Test
    void refusesADiscountThatIsZeroOrHundredPercent() {
        assertThatThrownBy(() -> new LongStayDiscountRule(30, 0, 7)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new LongStayDiscountRule(30, 10_000, 7)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void isInTheLongStayGroupSoOnlyTheBestPriorityDiscountApplies() {
        assertThat(new LongStayDiscountRule(30, 1000, 7).exclusiveGroup()).isEqualTo("LONG_STAY");
    }
}
