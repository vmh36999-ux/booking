package com.bookingplatform.pricing.domain.model;

import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Instant;
import java.util.UUID;

/**
 * Một cách bán một loại phòng: giá gốc mỗi đêm (đơn vị nhỏ nhất của tiền tệ) và
 * chính sách hủy.
 */
public record RatePlan(
        UUID id,
        UUID roomTypeId,
        UUID propertyId,
        String name,
        long baseAmountMinor,
        String currency,
        CancellationPolicy cancellationPolicy,
        boolean isDefault,
        Instant createdAt,
        Instant updatedAt) {

    public RatePlan withDetails(String newName, long newBaseAmountMinor, CancellationPolicy newPolicy, Instant now) {
        return new RatePlan(id, roomTypeId, propertyId, newName, newBaseAmountMinor, currency, newPolicy, isDefault,
                createdAt, now);
    }
}
