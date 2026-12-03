package com.bookingplatform.pricing.domain.model;

import java.time.LocalDate;

/** Giá riêng của một đêm, thay cho giá gốc của rate plan. */
public record DailyRate(LocalDate night, long amountMinor) {
}
