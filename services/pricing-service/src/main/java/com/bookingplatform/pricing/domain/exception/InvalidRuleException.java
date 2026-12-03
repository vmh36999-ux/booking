package com.bookingplatform.pricing.domain.exception;

/**
 * Quy tắc giá không hợp lệ (thiếu trường, sai khoảng giá trị). Sẽ thành 400
 * INVALID_RULE.
 */
public class InvalidRuleException extends RuntimeException {
    public InvalidRuleException(String message) {
        super(message);
    }
}
