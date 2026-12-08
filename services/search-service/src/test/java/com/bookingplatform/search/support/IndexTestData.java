package com.bookingplatform.search.support;

import com.bookingplatform.events.property.PropertySnapshot;
import com.bookingplatform.events.property.RoomTypeData;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Dữ liệu mẫu cho test: ảnh chụp khách sạn và các sự kiện dạng JSON như
 * property-service và pricing-service phát.
 */
public final class IndexTestData {

    /**
     * Mốc thời gian cố định; at(10) là 10 giây sau mốc. Sự kiện càng muộn càng có
     * số phiên bản lớn.
     */
    public static final Instant BASE = Instant.parse("2026-12-14T03:00:00Z");

    private IndexTestData() {
    }

    public static Instant at(int seconds) {
        return BASE.plusSeconds(seconds);
    }

    public static PropertySnapshot snapshot(UUID id, String name, String city, long priceFromMinor) {
        return new PropertySnapshot(id, UUID.randomUUID(), name, "Mo ta " + name, city, "VN", "1 Duong Test",
                16.0544, 108.2022, List.of("WIFI", "POOL"), 4, priceFromMinor, "VND",
                List.of(new RoomTypeData(UUID.randomUUID(), "Deluxe", 2, "2 giuong don", 10, priceFromMinor)));
    }

    /**
     * Sự kiện PropertyPublished hoặc PropertyUpdated dạng JSON (type chỉ định
     * loại).
     */
    public static String snapshotEventJson(String type, PropertySnapshot s, Instant occurredAt) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"type\":\"" + type + "\",\"version\":1,"
                + "\"occurredAt\":\"" + occurredAt + "\",\"aggregateId\":\"" + s.propertyId()
                + "\",\"correlationId\":null,"
                + "\"data\":{\"property\":{\"propertyId\":\"" + s.propertyId() + "\",\"hostId\":\"" + s.hostId() + "\","
                + "\"name\":\"" + s.name() + "\",\"description\":\"" + s.description() + "\",\"city\":\"" + s.city()
                + "\","
                + "\"country\":\"" + s.country() + "\",\"address\":\"" + s.address() + "\","
                + "\"latitude\":" + s.latitude() + ",\"longitude\":" + s.longitude() + ","
                + "\"amenities\":[\"WIFI\",\"POOL\"],\"maxGuests\":" + s.maxGuests() + ",\"priceFromMinor\":"
                + s.priceFromMinor()
                + ",\"currency\":\"" + s.currency() + "\",\"roomTypes\":[{\"roomTypeId\":\"" + UUID.randomUUID()
                + "\",\"name\":\"Deluxe\",\"maxGuests\":2,\"bedConfig\":\"2 giuong don\",\"totalRooms\":10,\"basePriceMinor\":"
                + s.priceFromMinor() + "}]}}}";
    }

    public static String unpublishedEventJson(UUID propertyId, Instant occurredAt) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"type\":\"PropertyUnpublished\",\"version\":1,"
                + "\"occurredAt\":\"" + occurredAt + "\",\"aggregateId\":\"" + propertyId + "\",\"correlationId\":null,"
                + "\"data\":{\"propertyId\":\"" + propertyId + "\",\"hostId\":\"" + UUID.randomUUID()
                + "\",\"reason\":\"HOST_UNPUBLISHED\"}}";
    }

    public static String priceChangedEventJson(UUID propertyId, long priceFromMinor, Instant occurredAt) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"type\":\"PriceChanged\",\"version\":1,"
                + "\"occurredAt\":\"" + occurredAt + "\",\"aggregateId\":\"" + propertyId + "\",\"correlationId\":null,"
                + "\"data\":{\"propertyId\":\"" + propertyId + "\",\"priceFromMinor\":" + priceFromMinor
                + ",\"currency\":\"VND\",\"changedAt\":\"" + occurredAt + "\"}}";
    }
}
