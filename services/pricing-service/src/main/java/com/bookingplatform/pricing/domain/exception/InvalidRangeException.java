package com.bookingplatform.pricing.domain.exception;

/**
 * Khoảng ngày hoặc số liệu của yêu cầu không hợp lệ. Sẽ thành 400
 * INVALID_RANGE.
 */
public class InvalidRangeException extends RuntimeException {
    public InvalidRangeException(String message) {
        super(message);
    }
}
