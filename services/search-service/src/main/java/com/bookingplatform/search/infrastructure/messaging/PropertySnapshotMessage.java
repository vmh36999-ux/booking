package com.bookingplatform.search.infrastructure.messaging;

import com.bookingplatform.events.property.PropertySnapshot;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Sự kiện PropertyPublished hoặc PropertyUpdated: phần dữ liệu có đúng một
 * "property" là ảnh chụp đầy đủ.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PropertySnapshotMessage(Data data) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Data(PropertySnapshot property) {
    }
}
