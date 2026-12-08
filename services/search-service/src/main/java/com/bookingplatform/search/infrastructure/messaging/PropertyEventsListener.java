package com.bookingplatform.search.infrastructure.messaging;

import com.bookingplatform.events.EventTypes;
import com.bookingplatform.events.Topics;
import com.bookingplatform.search.application.usecase.IndexProperty;
import com.bookingplatform.search.application.usecase.RemoveProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Nghe topic property.events:
 * PropertyPublished, PropertyUpdated -> thêm hoặc cập nhật khách sạn trong
 * index
 * PropertyUnpublished -> xóa khỏi index
 * Các loại sự kiện khác trên topic này (RoomTypeCreated...) không liên quan đến
 * tìm kiếm nên bỏ qua.
 */
@Component
public class PropertyEventsListener {
    private final ObjectMapper objectMapper;
    private final IndexProperty indexProperty;
    private final RemoveProperty removeProperty;

    public PropertyEventsListener(ObjectMapper objectMapper, IndexProperty indexProperty,
            RemoveProperty removeProperty) {
        this.objectMapper = objectMapper;
        this.indexProperty = indexProperty;
        this.removeProperty = removeProperty;
    }

    @KafkaListener(topics = Topics.PROPERTY_EVENTS)
    public void onMessage(String json) {
        handle(json);
    }

    /** Tách riêng để unit test gọi trực tiếp, không cần Kafka. */
    public void handle(String json) {
        EventHeader header = objectMapper.readValue(json, EventHeader.class);
        switch (header.type()) {
            case EventTypes.PROPERTY_PUBLISHED, EventTypes.PROPERTY_UPDATED -> {
                PropertySnapshotMessage message = objectMapper.readValue(json, PropertySnapshotMessage.class);
                indexProperty.handle(message.data().property(), header.occurredAt());
            }
            case EventTypes.PROPERTY_UNPUBLISHED -> {
                PropertyUnpublishedMessage message = objectMapper.readValue(json, PropertyUnpublishedMessage.class);
                removeProperty.handle(message.data().propertyId(), header.occurredAt());
            }
            default -> {
            }
        }
    }
}
