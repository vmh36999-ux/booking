package com.bookingplatform.search.domain.model;

import java.util.UUID;

public record PriceSignalEntry(
        UUID propertyId,
        PriceSignal price) {
}