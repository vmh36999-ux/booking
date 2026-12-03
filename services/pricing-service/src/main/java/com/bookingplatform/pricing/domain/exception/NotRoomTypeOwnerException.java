package com.bookingplatform.pricing.domain.exception;

/** Sẽ thành phản hồi 403 NOT_ROOM_TYPE_OWNER. */
public class NotRoomTypeOwnerException extends RuntimeException {
    public NotRoomTypeOwnerException() {
        super("You are not the owner of this room type");
    }
}
