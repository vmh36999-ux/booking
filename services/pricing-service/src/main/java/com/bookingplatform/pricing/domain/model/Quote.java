package com.bookingplatform.pricing.domain.model;

import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import com.bookingplatform.pricing.domain.pricing.NightLine;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Một báo giá đã CHỐT: lưu nguyên trong Redis đến khi hết hạn. Booking-service
 * lấy lại bằng quoteId để đặt phòng
 * ĐÚNG giá này, dù giá hay quy tắc đã đổi sau đó.
 *
 * nightlyPrices: giá từng đêm cho MỘT phòng. subtotalMinor: tổng tiền phòng cho
 * TẤT CẢ các phòng (rooms).
 */
public record Quote(
        UUID quoteId,
        UUID roomTypeId,
        UUID ratePlanId,
        String ratePlanName,
        CancellationPolicy cancellationPolicy,
        LocalDate freeCancellationUntil,
        String currency,
        LocalDate checkIn,
        LocalDate checkOut,
        int nights,
        int rooms,
        Integer guests,
        List<NightLine> nightlyPrices,
        long subtotalMinor,
        long serviceFeeMinor,
        long taxMinor,
        long totalMinor,
        Instant createdAt,
        Instant expiresAt) {
}
