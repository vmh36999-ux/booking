package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Used for both creating and updating a rate plan. Currency follows the
 * property and cannot be changed.
 */
public record RatePlanRequest(
        @NotBlank(message = "Name must not be blank") @Size(max = 100, message = "Name must be at most 100 characters") String name,
        @NotNull(message = "Base amount must not be null") @Min(value = 0, message = "Base amount must not be negative") @Max(value = 1_000_000_000_000L, message = "Base amount must be at most 1000000000000") Long baseAmountMinor,
        @NotNull(message = "Cancellation policy must not be null (NON_REFUNDABLE, FLEXIBLE, MODERATE, or STRICT)") CancellationPolicy cancellationPolicy) {
}