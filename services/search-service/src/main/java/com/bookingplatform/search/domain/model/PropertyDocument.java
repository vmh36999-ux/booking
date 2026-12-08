package com.bookingplatform.search.domain.model;

import com.bookingplatform.events.property.PropertySnapshot;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Biến "ảnh chụp" khách sạn trong sự kiện thành tài liệu (document) của index
 * "properties".
 * Tên trường trong Elasticsearch dùng snake_case (price_from, review_count,
 * max_guests) theo mapping.
 */
public final class PropertyDocument {

    private PropertyDocument() {
    }

    /**
     * @param price giá do pricing-service báo (nếu đã có): ƯU TIÊN hơn giá trong
     *              ảnh chụp,
     *              vì pricing-service là nơi giữ giá thật; giá trong ảnh chụp chỉ
     *              là giá gốc lúc tạo loại phòng.
     */
    public static Map<String, Object> toSource(PropertySnapshot snapshot, PriceSignal price, Instant indexedAt) {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("name", snapshot.name());
        source.put("description", snapshot.description());
        source.put("city", snapshot.city());
        source.put("country", snapshot.country());
        source.put("address", snapshot.address());
        Map<String, Object> location = new LinkedHashMap<>();
        location.put("lat", snapshot.latitude());
        location.put("lon", snapshot.longitude());
        source.put("location", location);
        source.put("amenities", snapshot.amenities() == null ? java.util.List.of() : snapshot.amenities());
        source.put("price_from", price != null ? price.priceFromMinor() : snapshot.priceFromMinor());
        source.put("currency", price != null ? price.currency() : snapshot.currency());
        if (price != null) {
            source.put("price_version", price.version());
        }
        source.put("review_count", 0); // đánh giá có từ tuần 16; rating để trống đến khi đó
        source.put("max_guests", snapshot.maxGuests());
        source.put("host_id", snapshot.hostId() == null ? null : snapshot.hostId().toString());
        source.put("indexed_at", indexedAt.toString());
        return source;
    }
}
