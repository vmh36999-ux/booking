package com.bookingplatform.search.infrastructure.messaging;

import com.bookingplatform.events.property.PropertyUnpublished;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PropertyUnpublishedMessage(PropertyUnpublished data) {
}
