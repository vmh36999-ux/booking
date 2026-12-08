package com.bookingplatform.search.infrastructure.messaging;

import com.bookingplatform.events.pricing.PriceChanged;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PriceChangedMessage(PriceChanged data) {
}
