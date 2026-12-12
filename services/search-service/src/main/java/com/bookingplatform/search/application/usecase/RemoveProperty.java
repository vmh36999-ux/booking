package com.bookingplatform.search.application.usecase;

import com.bookingplatform.search.application.coordination.SearchMutationLock;
import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.port.PropertyIndex;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * PropertyUnpublished: xóa khách sạn khỏi index.
 * Số phiên bản giúp lệnh xóa cũ không xóa nhầm lần đăng mới hơn.
 */
@Service
public class RemoveProperty {

    private final PropertyIndex index;
    private final SearchMutationLock mutationLock;

    public RemoveProperty(
            PropertyIndex index,
            SearchMutationLock mutationLock) {
        this.index = index;
        this.mutationLock = mutationLock;
    }

    public void handle(UUID propertyId, Instant occurredAt) {
        try (SearchMutationLock.Guard ignored = mutationLock.forMutation()) {
            index.delete(propertyId, EventVersions.of(occurredAt));
        }
    }
}