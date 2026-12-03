package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.model.Quote;
import com.bookingplatform.pricing.domain.pricing.AppliedRule;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Báo giá trả về cho client. Số tiền ở đơn vị nhỏ nhất của tiền tệ (đồng với
 * VND).
 * nightlyPrices là giá từng đêm cho MỘT phòng; subtotalMinor là tiền phòng của
 * TẤT CẢ các phòng.
 */
public record QuoteResponse(
        UUID quoteId,
        UUID roomTypeId,
        UUID ratePlanId,
        String ratePlanName,
        Cancellation cancellation,
        String currency,
        LocalDate checkIn,
        LocalDate checkOut,
        int nights,
        int rooms,
        Integer guests,
        List<Night> nightlyPrices,
        long subtotalMinor,
        long serviceFeeMinor,
        long taxMinor,
        long totalMinor,
        Instant createdAt,
        Instant expiresAt) {

    public record Cancellation(CancellationPolicy policy, boolean refundable, LocalDate freeCancellationUntil,
            int refundPercentAfterDeadline) {
    }

    public record Night(LocalDate night, long baseAmountMinor, long amountMinor, List<AppliedRule> appliedRules) {
    }

    public static QuoteResponse from(Quote q) {
        CancellationPolicy policy = q.cancellationPolicy();
        return new QuoteResponse(q.quoteId(), q.roomTypeId(), q.ratePlanId(), q.ratePlanName(),
                new Cancellation(policy, policy.refundable(), q.freeCancellationUntil(),
                        policy.refundPercentAfterDeadline()),
                q.currency(), q.checkIn(), q.checkOut(), q.nights(), q.rooms(), q.guests(),
                q.nightlyPrices().stream()
                        .map(n -> new Night(n.night(), n.baseAmountMinor(), n.finalAmountMinor(), n.appliedRules()))
                        .toList(),
                q.subtotalMinor(), q.serviceFeeMinor(), q.taxMinor(), q.totalMinor(), q.createdAt(), q.expiresAt());
    }
}
