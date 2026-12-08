package com.bookingplatform.search.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.search.application.usecase.UpdatePrice;
import com.bookingplatform.search.infrastructure.messaging.PricingEventsListener;
import com.bookingplatform.search.support.IndexTestData;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class PricingEventsListenerTest {

    private final UpdatePrice updatePrice = mock(UpdatePrice.class);
    private final PricingEventsListener listener = new PricingEventsListener(JsonMapper.builder().build(), updatePrice);

    private final UUID id = UUID.randomUUID();
    private final Instant occurredAt = Instant.parse("2026-12-14T03:22:11.123456Z");

    @Test
    void priceChangedUpdatesThePriceAtTheTimeOfTheEvent() {
        listener.handle(IndexTestData.priceChangedEventJson(id, 900_000, occurredAt));

        ArgumentCaptor<PriceChanged> captor = ArgumentCaptor.forClass(PriceChanged.class);
        verify(updatePrice).handle(captor.capture(), org.mockito.ArgumentMatchers.eq(occurredAt));
        assertThat(captor.getValue().propertyId()).isEqualTo(id);
        assertThat(captor.getValue().priceFromMinor()).isEqualTo(900_000L);
        assertThat(captor.getValue().currency()).isEqualTo("VND");
    }

    @Test
    void otherEventTypesAreIgnored() {
        listener.handle(IndexTestData.priceChangedEventJson(id, 900_000, occurredAt).replace("PriceChanged\",\"version",
                "SomethingElse\",\"version"));

        verifyNoInteractions(updatePrice);
    }

    @Test
    void unknownExtraFieldsAreTolerated() {
        String json = IndexTestData.priceChangedEventJson(id, 900_000, occurredAt)
                .replace("\"correlationId\":null,", "\"correlationId\":null,\"truongMoi\":1,");

        listener.handle(json);

        verify(updatePrice).handle(any(PriceChanged.class), org.mockito.ArgumentMatchers.eq(occurredAt));
    }

    @Test
    void malformedJsonThrowsSoTheErrorHandlerCanRetryAndDeadLetter() {
        assertThatThrownBy(() -> listener.handle("khong phai json")).isInstanceOf(RuntimeException.class);

        verifyNoInteractions(updatePrice);
    }
}
