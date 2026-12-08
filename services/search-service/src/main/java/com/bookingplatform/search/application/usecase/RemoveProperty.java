package com.bookingplatform.search.application.usecase;

import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.port.PropertyIndex;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * PropertyUnpublished: xóa khách sạn khỏi index. Có số phiên bản nên lệnh xóa
 * CŨ không xóa nhầm một lần đăng MỚI hơn.
 */
@Service
public class RemoveProperty {
    private final PropertyIndex index;

    public RemoveProperty(PropertyIndex index) {
        this.index = index;
    }

    public void handle(UUID propertyId, Instant occurredAt) {
        index.delete(propertyId, EventVersions.of(occurredAt));
    }
}
