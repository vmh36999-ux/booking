package com.bookingplatform.search.infrastructure.messaging;

import com.bookingplatform.events.EventTypes;
import com.bookingplatform.events.Topics;
import com.bookingplatform.search.application.usecase.UpdatePrice;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Nghe topic pricing.events: PriceChanged -> cập nhật "giá từ" của khách sạn
 * trong index.
 */
@Component
public class PricingEventsListener {

    private final ObjectMapper objectMapper;
    private final UpdatePrice updatePrice;

    public PricingEventsListener(ObjectMapper objectMapper, UpdatePrice updatePrice) {
        this.objectMapper = objectMapper;
        this.updatePrice = updatePrice;
    }

    @KafkaListener(topics = Topics.PRICING_EVENTS)
    public void onMessage(String json) {
        handle(json);
    }

    public void handle(String json) {
        EventHeader header = objectMapper.readValue(json, EventHeader.class);
        if (!EventTypes.PRICE_CHANGED.equals(header.type())) {
            return;
        }
        PriceChangedMessage message = objectMapper.readValue(json, PriceChangedMessage.class);
        updatePrice.handle(message.data(), header.occurredAt());
    }

}
