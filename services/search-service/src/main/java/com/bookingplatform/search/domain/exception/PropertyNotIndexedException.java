package com.bookingplatform.search.domain.exception;

/**
 * Khách sạn không có trong index (chưa đăng, đã gỡ đăng, hoặc chưa kịp đồng
 * bộ). Sẽ thành 404 PROPERTY_NOT_INDEXED.
 */
public class PropertyNotIndexedException extends RuntimeException {
    public PropertyNotIndexedException() {
        super("Property is not in the index");
    }
}
