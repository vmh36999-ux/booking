package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookingplatform.pricing.application.usecase.CreateQuote;
import com.bookingplatform.pricing.config.PricingProperties;
import com.bookingplatform.pricing.domain.exception.InvalidRangeException;
import com.bookingplatform.pricing.domain.exception.RatePlanNotFoundException;
import com.bookingplatform.pricing.domain.exception.RoomTypeNotFoundException;
import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import com.bookingplatform.pricing.domain.model.Quote;
import com.bookingplatform.pricing.domain.model.QuoteCommand;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.DailyRateRepository;
import com.bookingplatform.pricing.domain.port.PriceRuleRepository;
import com.bookingplatform.pricing.domain.port.QuoteStore;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CreateQuoteTest {

    private final RatePlanRepository plans = mock(RatePlanRepository.class);
    private final DailyRateRepository dailyRates = mock(DailyRateRepository.class);
    private final PriceRuleRepository rules = mock(PriceRuleRepository.class);
    private final QuoteStore store = mock(QuoteStore.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneOffset.UTC);
    private final PricingProperties properties = new PricingProperties(Duration.ofMinutes(15), 1000, 500, 30);
    private final CreateQuote service = new CreateQuote(plans, dailyRates, rules, store, properties, clock);

    private final Instant now = clock.instant();
    private final UUID roomType = UUID.randomUUID();
    private final UUID property = UUID.randomUUID();
    private final LocalDate monday = LocalDate.of(2026, 12, 14); // thứ Hai
    private final LocalDate thursday = LocalDate.of(2026, 12, 17); // thứ Năm

    private RatePlan plan(CancellationPolicy policy) {
        return new RatePlan(UUID.randomUUID(), roomType, property, "Standard", 1_000_000, "VND", policy, true, now,
                now);
    }

    private QuoteCommand command(LocalDate in, int nights, int rooms) {
        return new QuoteCommand(roomType, null, in, in.plusDays(nights), rooms, null);
    }

    private RatePlan defaultPlanWithoutOverridesOrRules(CancellationPolicy policy) {
        RatePlan plan = plan(policy);
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.of(plan));
        when(dailyRates.findAmounts(eq(plan.id()), any(), any())).thenReturn(Map.of());
        when(rules.findByRatePlan(plan.id())).thenReturn(List.of());
        return plan;
    }

    @Test
    void quotesTheDefaultPlanAndAddsServiceFeeAndTax() {
        RatePlan plan = defaultPlanWithoutOverridesOrRules(CancellationPolicy.FLEXIBLE);

        Quote quote = service.execute(command(monday, 3, 1));

        assertThat(quote.ratePlanId()).isEqualTo(plan.id());
        assertThat(quote.nights()).isEqualTo(3);
        assertThat(quote.nightlyPrices()).hasSize(3);
        assertThat(quote.subtotalMinor()).isEqualTo(3_000_000);
        assertThat(quote.serviceFeeMinor()).as("5%").isEqualTo(150_000);
        assertThat(quote.taxMinor()).as("10%").isEqualTo(300_000);
        assertThat(quote.totalMinor()).isEqualTo(3_450_000);
        assertThat(quote.currency()).isEqualTo("VND");
        assertThat(quote.freeCancellationUntil()).as("FLEXIBLE: trước nhận phòng 1 ngày")
                .isEqualTo(monday.minusDays(1));
    }

    @Test
    void theQuoteIsSavedWithTheConfiguredTtlAndExpiresAfterIt() {
        defaultPlanWithoutOverridesOrRules(CancellationPolicy.FLEXIBLE);

        Quote quote = service.execute(command(monday, 2, 1));

        verify(store).save(quote, Duration.ofMinutes(15));
        assertThat(quote.createdAt()).isEqualTo(now);
        assertThat(quote.expiresAt()).isEqualTo(now.plus(Duration.ofMinutes(15)));
    }

    @Test
    void aDailyRateReplacesTheBasePriceForThatNight() {
        RatePlan plan = plan(CancellationPolicy.FLEXIBLE);
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.of(plan));
        when(dailyRates.findAmounts(eq(plan.id()), any(), any())).thenReturn(Map.of(monday.plusDays(1), 1_500_000L));
        when(rules.findByRatePlan(plan.id())).thenReturn(List.of());

        Quote quote = service.execute(command(monday, 3, 1));

        assertThat(quote.subtotalMinor()).isEqualTo(3_500_000);
        assertThat(quote.nightlyPrices().get(1).baseAmountMinor()).isEqualTo(1_500_000);
    }

    @Test
    void appliesTheRatePlansRulesFromTheDatabase() {
        RatePlan plan = plan(CancellationPolicy.FLEXIBLE);
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.of(plan));
        when(dailyRates.findAmounts(eq(plan.id()), any(), any())).thenReturn(Map.of());
        when(rules.findByRatePlan(plan.id())).thenReturn(List.of(
                new PriceRuleDefinition(UUID.randomUUID(), plan.id(), RuleType.WEEKEND, 10, 2000, null, null, null,
                        now)));

        Quote quote = service.execute(command(thursday, 3, 1)); // Thu, Fri, Sat

        assertThat(quote.subtotalMinor()).isEqualTo(3_400_000);
        assertThat(quote.totalMinor()).as("3.400.000 + phí 170.000 + thuế 340.000").isEqualTo(3_910_000);
    }

    @Test
    void roomsMultiplyTheSubtotalButNotTheNightlyPrices() {
        defaultPlanWithoutOverridesOrRules(CancellationPolicy.FLEXIBLE);

        Quote quote = service.execute(command(monday, 3, 2));

        assertThat(quote.rooms()).isEqualTo(2);
        assertThat(quote.nightlyPrices())
                .allSatisfy(night -> assertThat(night.finalAmountMinor()).isEqualTo(1_000_000));
        assertThat(quote.subtotalMinor()).isEqualTo(6_000_000);
        assertThat(quote.serviceFeeMinor()).isEqualTo(300_000);
        assertThat(quote.taxMinor()).isEqualTo(600_000);
        assertThat(quote.totalMinor()).isEqualTo(6_900_000);
    }

    @Test
    void theSameInputGivesTheSameAmountsButADifferentQuoteId() {
        defaultPlanWithoutOverridesOrRules(CancellationPolicy.FLEXIBLE);

        Quote first = service.execute(command(monday, 3, 1));
        Quote second = service.execute(command(monday, 3, 1));

        assertThat(second.quoteId()).isNotEqualTo(first.quoteId());
        assertThat(second.nightlyPrices()).isEqualTo(first.nightlyPrices());
        assertThat(second.totalMinor()).isEqualTo(first.totalMinor());
    }

    @Test
    void usesTheNamedRatePlanWhenItBelongsToTheRoomType() {
        RatePlan special = new RatePlan(UUID.randomUUID(), roomType, property, "Không hoàn tiền", 800_000, "VND",
                CancellationPolicy.NON_REFUNDABLE, false, now, now);
        when(plans.findById(special.id())).thenReturn(Optional.of(special));
        when(dailyRates.findAmounts(eq(special.id()), any(), any())).thenReturn(Map.of());
        when(rules.findByRatePlan(special.id())).thenReturn(List.of());

        Quote quote = service.execute(new QuoteCommand(roomType, special.id(), monday, monday.plusDays(2), 1, 2));

        assertThat(quote.ratePlanName()).isEqualTo("Không hoàn tiền");
        assertThat(quote.subtotalMinor()).isEqualTo(1_600_000);
        assertThat(quote.freeCancellationUntil()).as("không hoàn tiền: không có hạn hủy miễn phí").isNull();
        assertThat(quote.guests()).isEqualTo(2);
    }

    @Test
    void aRatePlanOfAnotherRoomTypeIsNotFound() {
        RatePlan other = new RatePlan(UUID.randomUUID(), UUID.randomUUID(), property, "Khác", 800_000, "VND",
                CancellationPolicy.FLEXIBLE, true, now, now);
        when(plans.findById(other.id())).thenReturn(Optional.of(other));

        assertThatThrownBy(
                () -> service.execute(new QuoteCommand(roomType, other.id(), monday, monday.plusDays(2), 1, null)))
                .isInstanceOf(RatePlanNotFoundException.class);
    }

    @Test
    void aRoomTypeWithoutAnyPlanIsNotFound() {
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.execute(command(monday, 2, 1))).isInstanceOf(RoomTypeNotFoundException.class);
    }

    @Test
    void rejectsBadDatesAndAllowsToday() {
        assertThatThrownBy(() -> service.execute(command(monday, 0, 1))).isInstanceOf(InvalidRangeException.class);
        assertThatThrownBy(() -> service.execute(command(monday, 31, 1))).as("quá 30 đêm")
                .isInstanceOf(InvalidRangeException.class);
        assertThatThrownBy(() -> service.execute(command(LocalDate.of(2026, 12, 6), 2, 1))).as("quá khứ")
                .isInstanceOf(InvalidRangeException.class);

        defaultPlanWithoutOverridesOrRules(CancellationPolicy.FLEXIBLE);
        assertThat(service.execute(command(LocalDate.of(2026, 12, 7), 1, 1)).nights()).as("hôm nay thì được")
                .isEqualTo(1);
    }
}
