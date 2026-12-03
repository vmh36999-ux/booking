package com.bookingplatform.pricing.infrastructure.messaging;

import com.bookingplatform.events.EventTypes;
import com.bookingplatform.events.Topics;
import com.bookingplatform.pricing.application.usecase.InitializePricing;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Nghe topic property.events. Chỉ quan tâm RoomTypeCreated, các loại sự kiện
 * khác trên topic này bỏ qua.
 */
@Component
public class RoomTypeCreatedListener {
    private static final Logger log = LoggerFactory.getLogger(RoomTypeCreatedListener.class);

    private final ObjectMapper objectMapper;
    private final InitializePricing initializePricing;

    public RoomTypeCreatedListener(ObjectMapper objectMapper, InitializePricing initializePricing) {
        this.objectMapper = objectMapper;
        this.initializePricing = initializePricing;
    }

    @KafkaListener(topics = Topics.PROPERTY_EVENTS)
    public void onMessage(String json) {
        handle(json);
    }

    /** Tách riêng để unit test gọi trực tiếp, không cần Kafka. */
    public void handle(String json) {
        RoomTypeCreatedMessage message = objectMapper.readValue(json, RoomTypeCreatedMessage.class);
        if (!EventTypes.ROOM_TYPE_CREATED.equals(message.type())) {
            return;
        }
        RoomTypeCreatedMessage.Data data = message.data();
        boolean processed = initializePricing.handle(message.eventId(), data.roomTypeId(), data.propertyId(),
                data.hostId(), data.basePriceMinor(), data.currency());
        if (!processed) {
            log.info("Skipping already processed event: {}", message.eventId());
        }
    }
}
