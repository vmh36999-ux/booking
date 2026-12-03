package com.bookingplatform.pricing.api.exception;

import com.bookingplatform.common.web.ProblemFactory;
import com.bookingplatform.pricing.domain.exception.InvalidRangeException;
import com.bookingplatform.pricing.domain.exception.InvalidRuleException;
import com.bookingplatform.pricing.domain.exception.NotRoomTypeOwnerException;
import com.bookingplatform.pricing.domain.exception.QuoteNotFoundException;
import com.bookingplatform.pricing.domain.exception.RatePlanNotFoundException;
import com.bookingplatform.pricing.domain.exception.RoomTypeNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Lỗi nghiệp vụ của pricing-service. Lỗi chung (validation, JSON sai) do
 * CommonExceptionHandler xử lý.
 */
@RestControllerAdvice
public class PricingExceptionHandler {
    @ExceptionHandler(QuoteNotFoundException.class)
    public ProblemDetail quoteNotFound(QuoteNotFoundException ex) {
        return ProblemFactory.of(HttpStatus.NOT_FOUND, "QUOTE_NOT_FOUND", "Quote not found", ex.getMessage());
    }

    @ExceptionHandler(RatePlanNotFoundException.class)
    public ProblemDetail ratePlanNotFound(RatePlanNotFoundException ex) {
        return ProblemFactory.of(HttpStatus.NOT_FOUND, "RATE_PLAN_NOT_FOUND", "Rate plan not found", ex.getMessage());
    }

    @ExceptionHandler(RoomTypeNotFoundException.class)
    public ProblemDetail roomTypeNotFound(RoomTypeNotFoundException ex) {
        return ProblemFactory.of(HttpStatus.NOT_FOUND, "ROOM_TYPE_NOT_FOUND", "Room type not found", ex.getMessage());
    }

    @ExceptionHandler(NotRoomTypeOwnerException.class)
    public ProblemDetail notOwner(NotRoomTypeOwnerException ex) {
        return ProblemFactory.of(HttpStatus.FORBIDDEN, "NOT_ROOM_TYPE_OWNER", "Access denied", ex.getMessage());
    }

    @ExceptionHandler(InvalidRangeException.class)
    public ProblemDetail invalidRange(InvalidRangeException ex) {
        return ProblemFactory.of(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Invalid range", ex.getMessage());
    }

    @ExceptionHandler(InvalidRuleException.class)
    public ProblemDetail invalidRule(InvalidRuleException ex) {
        return ProblemFactory.of(HttpStatus.BAD_REQUEST, "INVALID_RULE", "Invalid pricing rule", ex.getMessage());
    }
}
