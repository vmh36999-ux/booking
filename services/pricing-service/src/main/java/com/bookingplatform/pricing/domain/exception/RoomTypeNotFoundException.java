package com.bookingplatform.pricing.domain.exception;

/** Sẽ thành phản hồi 404 ROOM_TYPE_NOT_FOUND. */
public class RoomTypeNotFoundException extends RuntimeException {
    public RoomTypeNotFoundException() {
        super("Room type not found (or room type has no pricing configured)");
    }
}
