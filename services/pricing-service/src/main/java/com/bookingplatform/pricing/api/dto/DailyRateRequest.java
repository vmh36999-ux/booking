package com.bookingplatform.pricing.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/** Đặt cùng một giá cho các đêm từ "from" đến TRƯỚC "to" (to không tính). */
public record DailyRateRequest(
        @NotNull(message = "from must not be null (format YYYY-MM-DD)") LocalDate from,
        @NotNull(message = "to must not be null (format YYYY-MM-DD)") LocalDate to,
        @NotNull(message = "amountMinor must not be null") @Min(value = 0, message = "Amount must not be negative") @Max(value = 1_000_000_000_000L, message = "Amount must be at most 1000000000000") Long amountMinor) {
}