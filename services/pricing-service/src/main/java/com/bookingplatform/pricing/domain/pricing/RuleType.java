package com.bookingplatform.pricing.domain.pricing;

/** Ba loại quy tắc giá. */
public enum RuleType {
    /** Phụ thu (hoặc giảm) cho các đêm cuối tuần: đêm thứ Sáu và đêm thứ Bảy. */
    WEEKEND,
    /** Phụ thu (hoặc giảm) cho các đêm trong một mùa (ví dụ Tết, hè). */
    SEASON,
    /** Giảm giá khi ở đủ số đêm tối thiểu. */
    LONG_STAY
}
