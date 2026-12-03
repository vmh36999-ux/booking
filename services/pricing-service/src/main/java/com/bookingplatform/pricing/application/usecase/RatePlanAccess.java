package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.pricing.domain.exception.NotRoomTypeOwnerException;
import com.bookingplatform.pricing.domain.exception.RatePlanNotFoundException;
import com.bookingplatform.pricing.domain.exception.RoomTypeNotFoundException;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.port.RoomTypeOwners;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** KIỂM TRA QUYỀN SỞ HỮU. Mọi thao tác ghi giá của host đều đi qua đây. */
@Component
public class RatePlanAccess {

    private final RatePlanRepository plans;
    private final RoomTypeOwners owners;

    public RatePlanAccess(RatePlanRepository plans, RoomTypeOwners owners) {
        this.plans = plans;
        this.owners = owners;
    }

    /**
     * 404 nếu không có rate plan; 403 nếu có nhưng loại phòng của nó không phải của
     * host này.
     */
    public RatePlan loadOwned(UUID hostId, UUID ratePlanId) {
        RatePlan plan = plans.findById(ratePlanId).orElseThrow(RatePlanNotFoundException::new);
        requireOwner(hostId, plan.roomTypeId());
        return plan;
    }

    /** 404 nếu không biết chủ loại phòng; 403 nếu chủ là người khác. */
    public void requireOwner(UUID hostId, UUID roomTypeId) {
        UUID owner = owners.findHostId(roomTypeId).orElseThrow(RoomTypeNotFoundException::new);
        if (!owner.equals(hostId)) {
            throw new NotRoomTypeOwnerException();
        }
    }
}
