package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.util.UUID;

public record RatePlanResponse(
        UUID id,
        UUID roomTypeId,
        String name,
        long baseAmountMinor,
        String currency,
        CancellationPolicy cancellationPolicy,
        boolean refundable,
        int refundPercentAfterDeadline,
        boolean isDefault) {

    public static RatePlanResponse from(RatePlan p) {
        CancellationPolicy policy = p.cancellationPolicy();
        return new RatePlanResponse(p.id(), p.roomTypeId(), p.name(), p.baseAmountMinor(), p.currency(), policy,
                policy.refundable(), policy.refundPercentAfterDeadline(), p.isDefault());
    }
}
