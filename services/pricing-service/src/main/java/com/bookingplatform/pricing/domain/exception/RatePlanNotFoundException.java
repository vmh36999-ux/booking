package com.bookingplatform.pricing.domain.exception;

/** Sẽ thành phản hồi 404 RATE_PLAN_NOT_FOUND. */
public class RatePlanNotFoundException extends RuntimeException {
    public RatePlanNotFoundException() {
        super("Rate plan not found");
    }
}
