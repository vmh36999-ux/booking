package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;
import java.util.List;

/**
 * Giá của MỘT đêm (cho một phòng): giá gốc, giá cuối sau khi áp quy tắc, và các
 * quy tắc đã áp theo thứ tự.
 */
public record NightLine(LocalDate night, long baseAmountMinor, long finalAmountMinor, List<AppliedRule> appliedRules) {
}
