package com.bookingplatform.search.domain.model;

/** Một khách sạn trong kết quả tìm kiếm quản trị. */
public record IndexedProperty(String id, String name, String city, String country, long priceFromMinor,
        String currency, int maxGuests) {
}
