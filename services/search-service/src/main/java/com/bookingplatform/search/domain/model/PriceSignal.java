package com.bookingplatform.search.domain.model;

/**
 * Giá một đêm thấp nhất của khách sạn do pricing-service báo, kèm số phiên bản
 * (thời điểm của sự kiện).
 */
public record PriceSignal(long priceFromMinor, String currency, long version) {
}
