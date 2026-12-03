package com.bookingplatform.events.pricing;

import java.time.Instant;
import java.util.UUID;

/**
 * Giá của một khách sạn đã đổi. Phát GOM THEO KHÁCH SẠN: host sửa giá 50 lần
 * trong vài giây thì chỉ có MỘT sự kiện.
 *
 * priceFromMinor: giá một đêm THẤP NHẤT hiện có của khách sạn, tính theo đơn vị
 * nhỏ nhất của tiền tệ,
 * CHƯA tính quy tắc giá (phụ thu, giảm giá). Search-service dùng để hiển thị
 * "giá từ".
 */
public record PriceChanged(UUID propertyId, long priceFromMinor, String currency, Instant changedAt) {
}
