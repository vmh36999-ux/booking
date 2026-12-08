package com.bookingplatform.search.domain.exception;

/**
 * Elasticsearch trả lỗi hoặc không phản hồi. Sẽ thành 503
 * SEARCH_BACKEND_UNAVAILABLE.
 */
public class IndexUnavailableException extends RuntimeException {
    public IndexUnavailableException(String message) {
        super(message);
    }
}
