package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookingplatform.pricing.application.usecase.HostPriceRules;
import com.bookingplatform.pricing.application.usecase.RatePlanAccess;
import com.bookingplatform.pricing.domain.exception.InvalidRuleException;
import com.bookingplatform.pricing.domain.exception.NotRoomTypeOwnerException;
import com.bookingplatform.pricing.domain.exception.RatePlanNotFoundException;
import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.PriceRuleRepository;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class HostPriceRulesTest {

    private final PriceRuleRepository rules = mock(PriceRuleRepository.class);
    private final RatePlanAccess access = mock(RatePlanAccess.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneOffset.UTC);
    private final HostPriceRules service = new HostPriceRules(rules, access, clock);

    private final UUID host = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();
    private final LocalDate dec24 = LocalDate.of(2026, 12, 24);
    private final LocalDate dec26 = LocalDate.of(2026, 12, 26);

    HostPriceRulesTest() {
        RatePlan plan = new RatePlan(planId, UUID.randomUUID(), UUID.randomUUID(), "Standard", 1_000_000, "VND",
                CancellationPolicy.FLEXIBLE, true, clock.instant(), clock.instant());
        when(access.loadOwned(host, planId)).thenReturn(plan);
        when(rules.insert(any(PriceRuleDefinition.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void addsAValidWeekendRule() {
        PriceRuleDefinition rule = service.add(host, planId, RuleType.WEEKEND, 20, 2000, null, null, null);

        assertThat(rule.type()).isEqualTo(RuleType.WEEKEND);
        assertThat(rule.priority()).isEqualTo(20);
        assertThat(rule.percentBasisPoints()).isEqualTo(2000);
        assertThat(rule.ratePlanId()).isEqualTo(planId);
    }

    @Test
    void addsAValidSeasonRuleAndALongStayRule() {
        assertThat(service.add(host, planId, RuleType.SEASON, 10, 5000, null, dec24, dec26).validFrom())
                .isEqualTo(dec24);
        assertThat(service.add(host, planId, RuleType.LONG_STAY, 30, 1000, 7, null, null).minNights()).isEqualTo(7);
    }

    @Test
    void aSeasonNeedsBothDatesInTheRightOrder() {
        assertThatThrownBy(() -> service.add(host, planId, RuleType.SEASON, 10, 5000, null, null, dec26))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.SEASON, 10, 5000, null, dec24, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.SEASON, 10, 5000, null, dec26, dec24))
                .isInstanceOf(InvalidRuleException.class);
    }

    @Test
    void aLongStayNeedsAMinimumOfAtLeastTwoNightsAndADiscountBetweenZeroAndAHundredPercent() {
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, 1000, null, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, 1000, 1, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, 1000, 31, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, 0, 7, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, 10_000, 7, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, -500, 7, null, null))
                .as("giảm giá phải là số dương").isInstanceOf(InvalidRuleException.class);
    }

    @Test
    void fieldsThatDoNotBelongToTheTypeAreRejectedInsteadOfSilentlyIgnored() {
        assertThatThrownBy(() -> service.add(host, planId, RuleType.WEEKEND, 20, 2000, 3, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.WEEKEND, 20, 2000, null, dec24, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.SEASON, 10, 5000, 3, dec24, dec26))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.LONG_STAY, 30, 1000, 7, dec24, null))
                .isInstanceOf(InvalidRuleException.class);
    }

    @Test
    void priorityAndAdjustmentMustBeWithinTheirRanges() {
        assertThatThrownBy(() -> service.add(host, planId, RuleType.WEEKEND, -1, 2000, null, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.WEEKEND, 1001, 2000, null, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.WEEKEND, 20, -10_000, null, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThatThrownBy(() -> service.add(host, planId, RuleType.WEEKEND, 20, 1_000_001, null, null, null))
                .isInstanceOf(InvalidRuleException.class);
        assertThat(service.add(host, planId, RuleType.WEEKEND, 0, -9_999, null, null, null).percentBasisPoints())
                .as("biên dưới hợp lệ").isEqualTo(-9_999);
    }

    @Test
    void addingToSomeoneElsesPlanIsForbidden() {
        UUID otherPlan = UUID.randomUUID();
        when(access.loadOwned(host, otherPlan)).thenThrow(new NotRoomTypeOwnerException());

        assertThatThrownBy(() -> service.add(host, otherPlan, RuleType.WEEKEND, 20, 2000, null, null, null))
                .isInstanceOf(NotRoomTypeOwnerException.class);
        verify(rules, never()).insert(any());
    }

    @Test
    void deletesARuleOfThePlanInThePath() {
        UUID ruleId = UUID.randomUUID();
        when(rules.findById(ruleId)).thenReturn(Optional.of(new PriceRuleDefinition(
                ruleId, planId, RuleType.WEEKEND, 20, 2000, null, null, null, clock.instant())));

        service.delete(host, planId, ruleId);

        verify(rules).delete(ruleId);
    }

    @Test
    void aRuleOfAnotherPlanCannotBeDeletedByChangingTheId() {
        UUID ruleId = UUID.randomUUID();
        when(rules.findById(ruleId)).thenReturn(Optional.of(new PriceRuleDefinition(
                ruleId, UUID.randomUUID(), RuleType.WEEKEND, 20, 2000, null, null, null, clock.instant())));

        assertThatThrownBy(() -> service.delete(host, planId, ruleId)).isInstanceOf(RatePlanNotFoundException.class);
        verify(rules, never()).delete(any());
    }
}
