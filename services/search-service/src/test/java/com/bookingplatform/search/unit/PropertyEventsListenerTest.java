package com.bookingplatform.search.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.bookingplatform.events.property.PropertySnapshot;
import com.bookingplatform.search.application.usecase.IndexProperty;
import com.bookingplatform.search.application.usecase.RemoveProperty;
import com.bookingplatform.search.infrastructure.messaging.PropertyEventsListener;
import com.bookingplatform.search.support.IndexTestData;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class PropertyEventsListenerTest {

    private final IndexProperty indexProperty = mock(IndexProperty.class);
    private final RemoveProperty removeProperty = mock(RemoveProperty.class);
    private final PropertyEventsListener listener = new PropertyEventsListener(JsonMapper.builder().build(),
            indexProperty, removeProperty);

    private final UUID id = UUID.randomUUID();
    private final PropertySnapshot snapshot = IndexTestData.snapshot(id, "Sunrise Hotel", "Da Nang", 1_200_000);
    private final Instant occurredAt = Instant.parse("2026-12-14T03:22:11.123456Z");

    @Test
    void propertyPublishedIndexesTheSnapshotAtTheTimeOfTheEvent() {
        listener.handle(IndexTestData.snapshotEventJson("PropertyPublished", snapshot, occurredAt));

        ArgumentCaptor<PropertySnapshot> captor = ArgumentCaptor.forClass(PropertySnapshot.class);
        verify(indexProperty).handle(captor.capture(), org.mockito.ArgumentMatchers.eq(occurredAt));
        PropertySnapshot read = captor.getValue();
        assertThat(read.propertyId()).isEqualTo(id);
        assertThat(read.name()).isEqualTo("Sunrise Hotel");
        assertThat(read.city()).isEqualTo("Da Nang");
        assertThat(read.latitude()).isEqualTo(16.0544);
        assertThat(read.amenities()).containsExactly("WIFI", "POOL");
        assertThat(read.priceFromMinor()).isEqualTo(1_200_000L);
        assertThat(read.roomTypes()).hasSize(1);
    }

    @Test
    void propertyUpdatedIsHandledTheSameWayAsPublished() {
        listener.handle(IndexTestData.snapshotEventJson("PropertyUpdated", snapshot, occurredAt));

        verify(indexProperty).handle(any(PropertySnapshot.class), org.mockito.ArgumentMatchers.eq(occurredAt));
    }

    @Test
    void propertyUnpublishedRemovesTheProperty() {
        listener.handle(IndexTestData.unpublishedEventJson(id, occurredAt));

        verify(removeProperty).handle(id, occurredAt);
        verifyNoInteractions(indexProperty);
    }

    @Test
    void otherEventTypesOnTheTopicAreIgnored() {
        listener.handle(IndexTestData.snapshotEventJson("RoomTypeCreated", snapshot, occurredAt));

        verifyNoInteractions(indexProperty, removeProperty);
    }

    @Test
    void unknownExtraFieldsAreTolerated() {
        String json = IndexTestData.snapshotEventJson("PropertyPublished", snapshot, occurredAt)
                .replace("\"correlationId\":null,", "\"correlationId\":null,\"truongMoi\":\"gia-tri\",");

        listener.handle(json);

        verify(indexProperty).handle(any(PropertySnapshot.class), org.mockito.ArgumentMatchers.eq(occurredAt));
    }

    @Test
    void malformedJsonThrowsSoTheErrorHandlerCanRetryAndDeadLetter() {
        assertThatThrownBy(() -> listener.handle("khong phai json")).isInstanceOf(RuntimeException.class);

        verifyNoInteractions(indexProperty, removeProperty);
    }
}
