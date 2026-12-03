package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import com.bookingplatform.pricing.domain.port.ProcessedEventRepository;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.port.RoomTypeOwners;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Khi có loại phòng mới (sự kiện RoomTypeCreated): tạo rate plan MẶC ĐỊNH với
 * giá gốc lấy từ sự kiện,
 * ghi nhớ chủ loại phòng, và đánh dấu khách sạn có giá đổi. Là IDEMPOTENT
 * CONSUMER: nhận trùng sự kiện thì bỏ qua.
 */
@Service
public class InitializePricing {

    static final String DEFAULT_PLAN_NAME = "Standard";

    private final ProcessedEventRepository processedEvents;
    private final RatePlanRepository plans;
    private final RoomTypeOwners owners;
    private final PriceChangeTracker tracker;
    private final Clock clock;

    public InitializePricing(ProcessedEventRepository processedEvents, RatePlanRepository plans,
            RoomTypeOwners owners, PriceChangeTracker tracker, Clock clock) {
        this.processedEvents = processedEvents;
        this.plans = plans;
        this.owners = owners;
        this.tracker = tracker;
        this.clock = clock;
    }

    /**
     * hostId có thể null (sự kiện cũ, phát trước khi RoomTypeCreated có hostId):
     * khi đó vẫn tạo rate plan
     * nhưng chưa ghi chủ, nên host chưa sửa được giá của loại phòng đó.
     * Trả true nếu đã xử lý, false nếu là sự kiện trùng.
     */
    @Transactional
    public boolean handle(UUID eventId, UUID roomTypeId, UUID propertyId, UUID hostId, long basePriceMinor,
            String currency) {
        if (!processedEvents.markProcessed(eventId)) {
            return false;
        }
        Instant now = clock.instant();
        if (plans.findDefaultByRoomType(roomTypeId).isEmpty()) {
            plans.insert(new RatePlan(UUID.randomUUID(), roomTypeId, propertyId, DEFAULT_PLAN_NAME, basePriceMinor,
                    currency, CancellationPolicy.FLEXIBLE, true, now, now));
        }
        if (hostId != null) {
            owners.register(roomTypeId, propertyId, hostId);
        }
        tracker.markChanged(propertyId, now);
        return true;
    }
}
