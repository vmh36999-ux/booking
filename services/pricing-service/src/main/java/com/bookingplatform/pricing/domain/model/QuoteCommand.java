package com.bookingplatform.pricing.domain.model;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Yêu cầu báo giá. ratePlanId null nghĩa là dùng rate plan mặc định của loại
 * phòng.
 */
public record QuoteCommand(UUID roomTypeId, UUID ratePlanId, LocalDate checkIn, LocalDate checkOut, int rooms,
        Integer guests) {
}
