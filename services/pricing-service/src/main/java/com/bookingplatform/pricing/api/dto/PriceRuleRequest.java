package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.pricing.RuleType;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;

/**
 * Thêm quy tắc giá. Các trường cần dùng tùy loại:
 * WEEKEND: percentBasisPoints (có dấu). SEASON: percentBasisPoints (có dấu),
 * validFrom, validTo.
 * LONG_STAY: percentBasisPoints (mức GIẢM, dương), minNights.
 * percentBasisPoints: 2000 là 20%. priority: số nhỏ chạy trước.
 */
public record PriceRuleRequest(
        @NotNull(message = "type must not be null (WEEKEND, SEASON, or LONG_STAY)") RuleType type,
        @NotNull(message = "priority must not be null") Integer priority,
        @NotNull(message = "percentBasisPoints must not be null") Integer percentBasisPoints,
        Integer minNights,
        LocalDate validFrom,
        LocalDate validTo) {
}