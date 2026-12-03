package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.bookingplatform.pricing.application.usecase.HostRatePlans;
import com.bookingplatform.pricing.application.usecase.RatePlanAccess;
import com.bookingplatform.pricing.domain.exception.InvalidRangeException;
import com.bookingplatform.pricing.domain.exception.NotRoomTypeOwnerException;
import com.bookingplatform.pricing.domain.exception.RoomTypeNotFoundException;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.DailyRateRepository;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class HostRatePlansTest {

    private final RatePlanRepository plans = mock(RatePlanRepository.class);
    private final DailyRateRepository dailyRates = mock(DailyRateRepository.class);
    private final PriceChangeTracker tracker = mock(PriceChangeTracker.class);
    private final RatePlanAccess access = mock(RatePlanAccess.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneOffset.UTC);
    private final HostRatePlans service = new HostRatePlans(plans, dailyRates, tracker, access, clock);

    private final Instant now = clock.instant();
    private final UUID host = UUID.randomUUID();
    private final UUID roomType = UUID.randomUUID();
    private final UUID property = UUID.randomUUID();
    private final LocalDate from = LocalDate.of(2026, 12, 24);
    private final LocalDate to = LocalDate.of(2026, 12, 27);

    private RatePlan plan() {
        return new RatePlan(UUID.randomUUID(), roomType, property, "Standard", 1_000_000, "VND",
                CancellationPolicy.FLEXIBLE, true, now, now);
    }

    @Test
    void createsAnExtraPlanUsingThePropertyAndCurrencyOfTheDefaultPlan() {
        RatePlan defaultPlan = plan();
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.of(defaultPlan));
        when(plans.insert(any(RatePlan.class))).thenAnswer(inv -> inv.getArgument(0));

        RatePlan created = service.create(host, roomType, "Không hoàn tiền", 800_000,
                CancellationPolicy.NON_REFUNDABLE);

        assertThat(created.propertyId()).isEqualTo(property);
        assertThat(created.currency()).isEqualTo("VND");
        assertThat(created.isDefault()).isFalse();
        assertThat(created.cancellationPolicy()).isEqualTo(CancellationPolicy.NON_REFUNDABLE);
        verify(tracker).markChanged(property, now);
    }

    @Test
    void creatingForAnotherHostsRoomTypeIsForbiddenBeforeAnythingChanges() {
        doThrow(new NotRoomTypeOwnerException()).when(access).requireOwner(host, roomType);

        assertThatThrownBy(() -> service.create(host, roomType, "X", 1, CancellationPolicy.FLEXIBLE))
                .isInstanceOf(NotRoomTypeOwnerException.class);

        verify(plans, never()).insert(any());
        verifyNoInteractions(tracker);
    }

    @Test
    void creatingForARoomTypeWithoutADefaultPlanIsNotFound() {
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(host, roomType, "X", 1, CancellationPolicy.FLEXIBLE))
                .isInstanceOf(RoomTypeNotFoundException.class);
    }

    @Test
    void updatesNameBaseAndPolicyAndMarksThePropertyChanged() {
        RatePlan plan = plan();
        when(access.loadOwned(host, plan.id())).thenReturn(plan);

        RatePlan updated = service.update(host, plan.id(), "Mới", 1_100_000, CancellationPolicy.STRICT);

        assertThat(updated.name()).isEqualTo("Mới");
        assertThat(updated.baseAmountMinor()).isEqualTo(1_100_000);
        assertThat(updated.cancellationPolicy()).isEqualTo(CancellationPolicy.STRICT);
        assertThat(updated.currency()).as("tiền tệ không đổi").isEqualTo("VND");
        verify(plans).update(updated);
        verify(tracker).markChanged(property, now);
    }

    @Test
    void updatingSomeoneElsesPlanIsForbidden() {
        UUID planId = UUID.randomUUID();
        when(access.loadOwned(host, planId)).thenThrow(new NotRoomTypeOwnerException());

        assertThatThrownBy(() -> service.update(host, planId, "X", 1, CancellationPolicy.FLEXIBLE))
                .isInstanceOf(NotRoomTypeOwnerException.class);
        verify(plans, never()).update(any());
    }

    @Test
    void setsDailyRatesForARangeAndMarksTheChange() {
        RatePlan plan = plan();
        when(access.loadOwned(host, plan.id())).thenReturn(plan);
        when(dailyRates.upsertRange(plan.id(), from, to, 1_500_000)).thenReturn(3);

        int nights = service.setDailyRates(host, plan.id(), from, to, 1_500_000);

        assertThat(nights).isEqualTo(3);
        verify(tracker).markChanged(property, now);
    }

    @Test
    void rejectsEmptyTooLongAndPastRangesForWriting() {
        RatePlan plan = plan();
        when(access.loadOwned(host, plan.id())).thenReturn(plan);

        assertThatThrownBy(() -> service.setDailyRates(host, plan.id(), from, from, 1))
                .isInstanceOf(InvalidRangeException.class);
        assertThatThrownBy(() -> service.setDailyRates(host, plan.id(), from, from.plusDays(367), 1))
                .isInstanceOf(InvalidRangeException.class);
        assertThatThrownBy(
                () -> service.setDailyRates(host, plan.id(), LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 9), 1))
                .as("ngày đã qua").isInstanceOf(InvalidRangeException.class);
        verify(dailyRates, never()).upsertRange(any(), any(), any(), anyLong());
    }

    @Test
    void clearingMarksAChangeOnlyWhenSomethingWasActuallyCleared() {
        RatePlan plan = plan();
        when(access.loadOwned(host, plan.id())).thenReturn(plan);
        when(dailyRates.deleteRange(plan.id(), from, to)).thenReturn(0, 2);

        assertThat(service.clearDailyRates(host, plan.id(), from, to)).isZero();
        verify(tracker, never()).markChanged(any(), any());

        assertThat(service.clearDailyRates(host, plan.id(), from, to)).isEqualTo(2);
        verify(tracker).markChanged(property, now);
    }

    @Test
    void listingDailyRatesChecksOwnershipAndAllowsReadingThePast() {
        RatePlan plan = plan();
        when(access.loadOwned(host, plan.id())).thenReturn(plan);

        service.listDailyRates(host, plan.id(), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));

        verify(dailyRates).list(plan.id(), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10));
        ArgumentCaptor<UUID> captor = ArgumentCaptor.forClass(UUID.class);
        verify(access).loadOwned(any(), captor.capture());
        assertThat(captor.getValue()).isEqualTo(plan.id());
    }
}
