package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.pricing.domain.pricing.RuleType;
import com.bookingplatform.pricing.domain.pricing.SeasonRule;
import com.bookingplatform.pricing.domain.pricing.StayContext;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class SeasonRuleTest {

    private final LocalDate from = LocalDate.of(2026, 12, 24);
    private final LocalDate to = LocalDate.of(2026, 12, 26);
    private final StayContext anyStay = new StayContext(from.minusDays(5), to.plusDays(5));

    @Test
    void bothEndsOfTheSeasonAreIncluded() {
        SeasonRule rule = new SeasonRule(10, 5000, from, to);

        assertThat(rule.appliesTo(anyStay, from.minusDays(1))).as("đêm trước mùa").isFalse();
        assertThat(rule.appliesTo(anyStay, from)).as("đêm đầu mùa").isTrue();
        assertThat(rule.appliesTo(anyStay, from.plusDays(1))).isTrue();
        assertThat(rule.appliesTo(anyStay, to)).as("đêm cuối mùa").isTrue();
        assertThat(rule.appliesTo(anyStay, to.plusDays(1))).as("đêm sau mùa").isFalse();
    }

    @Test
    void aOneDaySeasonIsAllowed() {
        SeasonRule rule = new SeasonRule(10, 5000, from, from);

        assertThat(rule.appliesTo(anyStay, from)).isTrue();
        assertThat(rule.appliesTo(anyStay, from.plusDays(1))).isFalse();
    }

    @Test
    void aSeasonCannotEndBeforeItStarts() {
        assertThatThrownBy(() -> new SeasonRule(10, 5000, to, from)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void raisesOrLowersThePrice() {
        assertThat(new SeasonRule(10, 5000, from, to).apply(1_000_000)).as("cao điểm +50%").isEqualTo(1_500_000);
        assertThat(new SeasonRule(10, -2000, from, to).apply(1_000_000)).as("thấp điểm -20%").isEqualTo(800_000);
    }

    @Test
    void isInTheSeasonGroupSoOverlappingSeasonsExcludeEachOther() {
        SeasonRule rule = new SeasonRule(10, 5000, from, to);

        assertThat(rule.type()).isEqualTo(RuleType.SEASON);
        assertThat(rule.exclusiveGroup()).isEqualTo("SEASON");
        assertThat(rule.percentBasisPoints()).isEqualTo(5000);
    }
}
