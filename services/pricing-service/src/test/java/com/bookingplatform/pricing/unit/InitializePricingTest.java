package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookingplatform.pricing.application.usecase.InitializePricing;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import com.bookingplatform.pricing.domain.port.ProcessedEventRepository;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.port.RoomTypeOwners;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class InitializePricingTest {

    private final ProcessedEventRepository processedEvents = mock(ProcessedEventRepository.class);
    private final RatePlanRepository plans = mock(RatePlanRepository.class);
    private final RoomTypeOwners owners = mock(RoomTypeOwners.class);
    private final PriceChangeTracker tracker = mock(PriceChangeTracker.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneOffset.UTC);
    private final InitializePricing service = new InitializePricing(processedEvents, plans, owners, tracker, clock);

    private final UUID eventId = UUID.randomUUID();
    private final UUID roomType = UUID.randomUUID();
    private final UUID property = UUID.randomUUID();
    private final UUID host = UUID.randomUUID();

    @Test
    void createsTheDefaultPlanFromTheEventAndRecordsTheOwner() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.empty());

        boolean processed = service.handle(eventId, roomType, property, host, 1_200_000L, "VND");

        assertThat(processed).isTrue();
        ArgumentCaptor<RatePlan> captor = ArgumentCaptor.forClass(RatePlan.class);
        verify(plans).insert(captor.capture());
        RatePlan plan = captor.getValue();
        assertThat(plan.roomTypeId()).isEqualTo(roomType);
        assertThat(plan.propertyId()).isEqualTo(property);
        assertThat(plan.baseAmountMinor()).isEqualTo(1_200_000L);
        assertThat(plan.currency()).isEqualTo("VND");
        assertThat(plan.isDefault()).isTrue();
        assertThat(plan.cancellationPolicy()).isEqualTo(CancellationPolicy.FLEXIBLE);
        verify(owners).register(roomType, property, host);
        verify(tracker).markChanged(property, clock.instant());
    }

    @Test
    void duplicateEventIsIgnoredCompletely() {
        when(processedEvents.markProcessed(eventId)).thenReturn(false);

        assertThat(service.handle(eventId, roomType, property, host, 1_200_000L, "VND")).isFalse();

        verify(plans, never()).insert(any());
        verify(owners, never()).register(any(), any(), any());
        verify(tracker, never()).markChanged(any(), any());
    }

    @Test
    void anOldEventWithoutHostIdStillCreatesThePlanButNoOwner() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.empty());

        service.handle(eventId, roomType, property, null, 900_000L, "VND");

        verify(plans).insert(any(RatePlan.class));
        verify(owners, never()).register(any(), any(), any());
    }

    @Test
    void doesNotCreateASecondDefaultPlan() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
        RatePlan existing = new RatePlan(UUID.randomUUID(), roomType, property, "Standard", 1_000_000, "VND",
                CancellationPolicy.FLEXIBLE, true, clock.instant(), clock.instant());
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.of(existing));

        service.handle(eventId, roomType, property, host, 1_200_000L, "VND");

        verify(plans, never()).insert(any());
        verify(owners).register(eq(roomType), eq(property), eq(host));
    }

    @Test
    void marksThePropertyAsHavingAChangedPrice() {
        when(processedEvents.markProcessed(eventId)).thenReturn(true);
        when(plans.findDefaultByRoomType(roomType)).thenReturn(Optional.empty());

        service.handle(eventId, roomType, property, host, 1_200_000L, "VND");

        verify(tracker).markChanged(eq(property), any(Instant.class));
    }
}
