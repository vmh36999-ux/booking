package com.bookingplatform.pricing.domain.model;

/** Giá một đêm thấp nhất của một khách sạn (chưa tính quy tắc giá). */
public record PriceFrom(String currency, long amountMinor) {
}
