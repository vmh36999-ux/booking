package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Kỳ lưu trú đang được báo giá: từ ngày nhận phòng đến TRƯỚC ngày trả phòng.
 */
public record StayContext(LocalDate checkIn, LocalDate checkOut) {

    public int nights() {
        return (int) ChronoUnit.DAYS.between(checkIn, checkOut);
    }
}
