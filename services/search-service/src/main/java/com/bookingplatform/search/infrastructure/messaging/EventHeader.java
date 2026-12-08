package com.bookingplatform.search.infrastructure.messaging;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;

/**
 * Phần đầu của mọi sự kiện: đủ để biết LOẠI sự kiện gì và xảy ra LÚC NÀO, trước
 * khi đọc phần dữ liệu.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EventHeader(UUID eventId, String type, Instant occurredAt) {
}
