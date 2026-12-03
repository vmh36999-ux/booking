package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.model.QuoteCommand;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Xin báo giá. ratePlanId không gửi thì dùng rate plan mặc định; rooms không
 * gửi thì mặc định 1 phòng.
 */
public record QuoteRequest(
        @NotNull(message = "roomTypeId must not be null") UUID roomTypeId,
        UUID ratePlanId,
        @NotNull(message = "checkIn must not be null (format YYYY-MM-DD)") LocalDate checkIn,
        @NotNull(message = "checkOut must not be null (format YYYY-MM-DD)") LocalDate checkOut,
        @Min(value = 1, message = "rooms must be at least 1") @Max(value = 20, message = "rooms must be at most 20") Integer rooms,
        @Min(value = 1, message = "guests must be at least 1") @Max(value = 50, message = "guests must be at most 50") Integer guests) {

    public QuoteCommand toCommand() {
        return new QuoteCommand(roomTypeId, ratePlanId, checkIn, checkOut, rooms == null ? 1 : rooms, guests);
    }
}