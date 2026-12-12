package com.bookingplatform.search.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookingplatform.events.property.PropertySnapshot;
import com.bookingplatform.search.application.usecase.IndexProperty;
import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.port.PropertyIndex;
import com.bookingplatform.search.domain.port.SignalStore;
import com.bookingplatform.search.support.IndexTestData;
import com.bookingplatform.search.application.coordination.SearchMutationLock;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class IndexPropertyTest {

    private final PropertyIndex index = mock(PropertyIndex.class);
    private final SignalStore signals = mock(SignalStore.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-14T03:00:00Z"), ZoneOffset.UTC);
    private final SearchMutationLock mutationLock = new SearchMutationLock();
    private final IndexProperty useCase = new IndexProperty(index, signals, clock, mutationLock);
    private final UUID id = UUID.randomUUID();
    private final PropertySnapshot snapshot = IndexTestData.snapshot(id, "Sunrise Hotel", "Da Nang", 1_200_000);
    private final Instant occurredAt = IndexTestData.at(10);

    @SuppressWarnings("unchecked")
    private Map<String, Object> writtenSource() {
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(index).upsert(eq(id), captor.capture(), eq(EventVersions.of(occurredAt)));
        return captor.getValue();
    }

    @Test
    void writesTheDocumentWithTheVersionOfTheEvent() {
        when(signals.findPrice(id)).thenReturn(Optional.empty());

        useCase.handle(snapshot, occurredAt);

        Map<String, Object> source = writtenSource();
        assertThat(source).containsEntry("name", "Sunrise Hotel").containsEntry("price_from", 1_200_000L);
        verify(index, never()).applyPrice(any(), any());
    }

    @Test
    void usesThePriceKnownFromThePricingServiceInsteadOfTheSnapshotPrice() {
        PriceSignal known = new PriceSignal(900_000, "VND", 5L);
        when(signals.findPrice(id)).thenReturn(Optional.of(known));

        useCase.handle(snapshot, occurredAt);

        assertThat(writtenSource()).containsEntry("price_from", 900_000L).containsEntry("price_version", 5L);
        verify(index, never()).applyPrice(any(), any());
    }

    @Test
    void aPriceThatAppearsWhileWritingIsAppliedRightAfter() {
        PriceSignal late = new PriceSignal(700_000, "VND", 9L);
        when(signals.findPrice(id)).thenReturn(Optional.empty(), Optional.of(late));

        useCase.handle(snapshot, occurredAt);

        verify(index).applyPrice(id, late);
    }

    @Test
    void aNewerPriceThanTheOneUsedIsAppliedRightAfter() {
        PriceSignal first = new PriceSignal(900_000, "VND", 5L);
        PriceSignal newer = new PriceSignal(800_000, "VND", 8L);
        when(signals.findPrice(id)).thenReturn(Optional.of(first), Optional.of(newer));

        useCase.handle(snapshot, occurredAt);

        verify(index).applyPrice(id, newer);
    }

    @Test
    void anUnchangedPriceIsNotAppliedAgain() {
        PriceSignal same = new PriceSignal(900_000, "VND", 5L);
        when(signals.findPrice(id)).thenReturn(Optional.of(same), Optional.of(same));

        useCase.handle(snapshot, occurredAt);

        verify(index, never()).applyPrice(any(), any());
    }
}
