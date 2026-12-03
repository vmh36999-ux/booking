package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.pricing.domain.pricing.RuleType;
import com.bookingplatform.pricing.domain.pricing.StayContext;
import com.bookingplatform.pricing.domain.pricing.WeekendSurchargeRule;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WeekendSurchargeRuleTest {

    private final LocalDate monday = LocalDate.of(2026, 12, 14);
    private final StayContext stay = new StayContext(monday, monday.plusDays(7));

    @Test
    void appliesOnlyToFridayAndSaturdayNights() {
        WeekendSurchargeRule rule = new WeekendSurchargeRule(10, 2000);

        List<DayOfWeek> days = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate night = monday.plusDays(i);
            if (rule.appliesTo(stay, night)) {
                days.add(night.getDayOfWeek());
            }
        }

        assertThat(days).containsExactly(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY);
    }

    @Test
    void addsThePercentage() {
        assertThat(new WeekendSurchargeRule(10, 2000).apply(1_000_000)).isEqualTo(1_200_000);
    }

    @Test
    void canAlsoBeADiscountWhenNegative() {
        assertThat(new WeekendSurchargeRule(10, -1000).apply(1_000_000)).isEqualTo(900_000);
    }

    @Test
    void describesItselfAndStacksWithEverythingElse() {
        WeekendSurchargeRule rule = new WeekendSurchargeRule(10, 2000);

        assertThat(rule.type()).isEqualTo(RuleType.WEEKEND);
        assertThat(rule.priority()).isEqualTo(10);
        assertThat(rule.percentBasisPoints()).isEqualTo(2000);
        assertThat(rule.exclusiveGroup()).as("null nghĩa là cộng dồn").isNull();
    }
}
