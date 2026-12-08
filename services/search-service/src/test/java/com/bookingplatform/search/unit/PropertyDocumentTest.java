package com.bookingplatform.search.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.events.property.PropertySnapshot;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.PropertyDocument;
import com.bookingplatform.search.support.IndexTestData;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PropertyDocumentTest {

    private final UUID id = UUID.randomUUID();
    private final Instant indexedAt = Instant.parse("2026-12-14T03:00:00Z");

    private PropertySnapshot snapshot() {
        return IndexTestData.snapshot(id, "Sunrise Hotel", "Da Nang", 1_200_000);
    }

    @Test
    void mapsEverySnapshotFieldToTheSnakeCaseFieldsOfTheMapping() {
        Map<String, Object> source = PropertyDocument.toSource(snapshot(), null, indexedAt);

        assertThat(source).containsEntry("name", "Sunrise Hotel").containsEntry("city", "Da Nang")
                .containsEntry("country", "VN")
                .containsEntry("address", "1 Duong Test").containsEntry("currency", "VND")
                .containsEntry("price_from", 1_200_000L).containsEntry("max_guests", 4)
                .containsEntry("review_count", 0).containsEntry("indexed_at", "2026-12-14T03:00:00Z");
        assertThat(source.get("amenities")).isEqualTo(List.of("WIFI", "POOL"));
        assertThat(source.get("host_id")).as("host_id là chuỗi UUID của chủ khách sạn").isInstanceOf(String.class);
    }

    @Test
    void locationIsALatLonObjectSoElasticsearchReadsItAsAGeoPoint() {
        Map<String, Object> source = PropertyDocument.toSource(snapshot(), null, indexedAt);

        assertThat(source.get("location")).isEqualTo(Map.of("lat", 16.0544, "lon", 108.2022));
    }

    @Test
    void thePriceFromThePricingServiceOverridesTheSnapshotPrice() {
        Map<String, Object> source = PropertyDocument.toSource(snapshot(), new PriceSignal(900_000, "USD", 77L),
                indexedAt);

        assertThat(source).containsEntry("price_from", 900_000L).containsEntry("currency", "USD")
                .containsEntry("price_version", 77L);
    }

    @Test
    void withoutAPricingPriceThereIsNoPriceVersion() {
        assertThat(PropertyDocument.toSource(snapshot(), null, indexedAt)).doesNotContainKey("price_version");
    }

    @Test
    void ratingIsLeftOutUntilReviewsExist() {
        assertThat(PropertyDocument.toSource(snapshot(), null, indexedAt)).doesNotContainKey("rating");
    }

    @Test
    void missingAmenitiesBecomeAnEmptyList() {
        PropertySnapshot s = snapshot();
        PropertySnapshot noAmenities = new PropertySnapshot(s.propertyId(), s.hostId(), s.name(), s.description(),
                s.city(),
                s.country(), s.address(), s.latitude(), s.longitude(), null, s.maxGuests(), s.priceFromMinor(),
                s.currency(), s.roomTypes());

        assertThat(PropertyDocument.toSource(noAmenities, null, indexedAt).get("amenities")).isEqualTo(List.of());
    }
}
