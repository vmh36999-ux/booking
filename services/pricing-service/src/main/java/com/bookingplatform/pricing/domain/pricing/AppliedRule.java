package com.bookingplatform.pricing.domain.pricing;

/**
 * Một quy tắc đã được áp cho một đêm, và mức điều chỉnh của nó (có dấu: +2000
 * là tăng 20%, -1000 là giảm 10%).
 */
public record AppliedRule(RuleType type, int percentBasisPoints) {
}
