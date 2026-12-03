package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.pricing.domain.exception.InvalidRangeException;
import com.bookingplatform.pricing.domain.exception.RoomTypeNotFoundException;
import com.bookingplatform.pricing.domain.model.DailyRate;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.DailyRateRepository;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Việc của HOST: quản lý rate plan, giá theo ngày và chính sách hủy. Mọi thao
 * tác kiểm tra quyền sở hữu trước.
 */
@Service
public class HostRatePlans {

    private static final int MAX_RANGE_DAYS = 366;

    private final RatePlanRepository plans;
    private final DailyRateRepository dailyRates;
    private final PriceChangeTracker tracker;
    private final RatePlanAccess access;
    private final Clock clock;

    public HostRatePlans(RatePlanRepository plans, DailyRateRepository dailyRates, PriceChangeTracker tracker,
            RatePlanAccess access, Clock clock) {
        this.plans = plans;
        this.dailyRates = dailyRates;
        this.tracker = tracker;
        this.access = access;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RatePlan> list(UUID hostId, UUID roomTypeId) {
        access.requireOwner(hostId, roomTypeId);
        return plans.findByRoomType(roomTypeId);
    }

    /**
     * Thêm một rate plan (không phải mặc định). Khách sạn và tiền tệ lấy theo rate
     * plan mặc định của loại phòng.
     */
    @Transactional
    public RatePlan create(UUID hostId, UUID roomTypeId, String name, long baseAmountMinor, CancellationPolicy policy) {
        access.requireOwner(hostId, roomTypeId);
        RatePlan base = plans.findDefaultByRoomType(roomTypeId).orElseThrow(RoomTypeNotFoundException::new);
        Instant now = clock.instant();
        RatePlan created = plans.insert(new RatePlan(UUID.randomUUID(), roomTypeId, base.propertyId(), name,
                baseAmountMinor, base.currency(), policy, false, now, now));
        tracker.markChanged(created.propertyId(), now);
        return created;
    }

    @Transactional
    public RatePlan update(UUID hostId, UUID ratePlanId, String name, long baseAmountMinor, CancellationPolicy policy) {
        RatePlan plan = access.loadOwned(hostId, ratePlanId);
        Instant now = clock.instant();
        RatePlan updated = plan.withDetails(name, baseAmountMinor, policy, now);
        plans.update(updated);
        tracker.markChanged(plan.propertyId(), now);
        return updated;
    }

    /** Đặt cùng một giá cho các đêm trong [from, to). Trả về số đêm đã đặt. */
    @Transactional
    public int setDailyRates(UUID hostId, UUID ratePlanId, LocalDate from, LocalDate to, long amountMinor) {
        RatePlan plan = access.loadOwned(hostId, ratePlanId);
        validateRange(from, to, true);
        int nights = dailyRates.upsertRange(ratePlanId, from, to, amountMinor);
        tracker.markChanged(plan.propertyId(), clock.instant());
        return nights;
    }

    /**
     * Xóa giá riêng của các đêm trong [from, to): các đêm đó trở về giá gốc. Trả về
     * số đêm đã xóa.
     */
    @Transactional
    public int clearDailyRates(UUID hostId, UUID ratePlanId, LocalDate from, LocalDate to) {
        RatePlan plan = access.loadOwned(hostId, ratePlanId);
        validateRange(from, to, true);
        int cleared = dailyRates.deleteRange(ratePlanId, from, to);
        if (cleared > 0) {
            tracker.markChanged(plan.propertyId(), clock.instant());
        }
        return cleared;
    }

    @Transactional(readOnly = true)
    public List<DailyRate> listDailyRates(UUID hostId, UUID ratePlanId, LocalDate from, LocalDate to) {
        access.loadOwned(hostId, ratePlanId);
        validateRange(from, to, false);
        return dailyRates.list(ratePlanId, from, to);
    }

    /** forWrite: khi ghi thì không cho đụng tới các ngày đã qua. */
    private void validateRange(LocalDate from, LocalDate to, boolean forWrite) {
        if (!to.isAfter(from)) {
            throw new InvalidRangeException("End date must be after start date");
        }
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) {
            throw new InvalidRangeException("Maximum of " + MAX_RANGE_DAYS + " days per request");
        }
        if (forWrite && from.isBefore(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC))) {
            throw new InvalidRangeException("Cannot update pricing for past dates");
        }
    }
}
