package com.bookingplatform.pricing.domain.exception;

/** Sẽ thành phản hồi 404 QUOTE_NOT_FOUND. */
public class QuoteNotFoundException extends RuntimeException {
    public QuoteNotFoundException() {
        super("Quote not found, or quote has expired");
    }
}
