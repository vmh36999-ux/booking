package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookingplatform.common.outbox.OutboxWriter;
import com.bookingplatform.events.EventEnvelope;
import com.bookingplatform.events.EventTypes;
import com.bookingplatform.events.Topics;
import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.pricing.application.usecase.PublishPriceChanges;
import com.bookingplatform.pricing.domain.model.PriceFrom;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

@SuppressWarnings({ "rawtypes", "unchecked" })
class PublishPriceChangesTest {

    private final PriceChangeTracker tracker = mock(PriceChangeTracker.class);
    private final OutboxWriter outbox = mock(OutboxWriter.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneOffset.UTC);
    private final PublishPriceChanges service = new PublishPriceChanges(tracker, outbox, clock, 100);

    private final LocalDate today = LocalDate.of(2026, 12, 7);
    private final UUID propertyA = UUID.randomUUID();
    private final UUID propertyB = UUID.randomUUID();

    @Test
    void publishesExactlyOneEventPerPendingProperty() {
        when(tracker.lockPending(100)).thenReturn(List.of(propertyA, propertyB));
        when(tracker.priceFrom(propertyA, today)).thenReturn(Optional.of(new PriceFrom("VND", 900_000)));
        when(tracker.priceFrom(propertyB, today)).thenReturn(Optional.of(new PriceFrom("USD", 7_500)));

        int published = service.execute();

        assertThat(published).isEqualTo(2);
        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(outbox, times(2)).write(eq(Topics.PRICING_EVENTS), captor.capture());
        List<EventEnvelope> envelopes = captor.getAllValues();
        assertThat(envelopes).allSatisfy(e -> assertThat(e.type()).isEqualTo(EventTypes.PRICE_CHANGED));
        PriceChanged first = (PriceChanged) envelopes.get(0).data();
        assertThat(first.propertyId()).isEqualTo(propertyA);
        assertThat(first.priceFromMinor()).isEqualTo(900_000);
        assertThat(first.currency()).isEqualTo("VND");
        assertThat(first.changedAt()).isEqualTo(clock.instant());
        assertThat(((PriceChanged) envelopes.get(1).data()).priceFromMinor()).isEqualTo(7_500);
    }

    @Test
    void clearsEveryPendingPropertyAfterwards() {
        when(tracker.lockPending(100)).thenReturn(List.of(propertyA, propertyB));
        when(tracker.priceFrom(any(), eq(today))).thenReturn(Optional.of(new PriceFrom("VND", 900_000)));

        service.execute();

        verify(tracker).clear(List.of(propertyA, propertyB));
    }

    @Test
    void aPropertyWithoutAnyPlanPublishesNothingButIsStillCleared() {
        when(tracker.lockPending(100)).thenReturn(List.of(propertyA));
        when(tracker.priceFrom(propertyA, today)).thenReturn(Optional.empty());

        assertThat(service.execute()).isZero();

        verify(outbox, never()).write(any(), any());
        verify(tracker).clear(List.of(propertyA));
    }

    @Test
    void nothingPendingDoesNothingAtAll() {
        when(tracker.lockPending(100)).thenReturn(List.of());

        assertThat(service.execute()).isZero();

        verify(outbox, never()).write(any(), any());
        verify(tracker, never()).clear(any());
    }

    @Test
    void theEventIsKeyedByThePropertyIdSoKafkaKeepsItsEventsInOrder() {
        when(tracker.lockPending(100)).thenReturn(List.of(propertyA));
        when(tracker.priceFrom(propertyA, today)).thenReturn(Optional.of(new PriceFrom("VND", 900_000)));

        service.execute();

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(outbox).write(eq(Topics.PRICING_EVENTS), captor.capture());
        assertThat(captor.getValue().aggregateId()).isEqualTo(propertyA.toString());
    }
}
