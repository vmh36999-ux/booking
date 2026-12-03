package com.bookingplatform.pricing.infrastructure.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;

/**
 * Phần của sự kiện RoomTypeCreated mà pricing-service CẦN đọc: loại phòng,
 * khách sạn, chủ, giá gốc và tiền tệ.
 * Trường nào thừa thì bỏ qua (ignoreUnknown); sự kiện cũ thiếu hostId thì đọc
 * ra null.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RoomTypeCreatedMessage(
        UUID eventId,
        String type,
        int version,
        Instant occurredAt,
        String aggregateId,
        String correlationId,
        Data data) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data(UUID propertyId, UUID hostId, UUID roomTypeId, String name, long basePriceMinor,
            String currency) {
    }
}
