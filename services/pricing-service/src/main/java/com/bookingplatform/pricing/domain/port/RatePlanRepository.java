package com.bookingplatform.pricing.domain.port;

import com.bookingplatform.pricing.domain.model.RatePlan;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RatePlanRepository {

    RatePlan insert(RatePlan plan);

    Optional<RatePlan> findById(UUID id);

    /** Mặc định trước, rồi theo thứ tự tạo. */
    List<RatePlan> findByRoomType(UUID roomTypeId);

    /** Rate plan mặc định của loại phòng. */
    Optional<RatePlan> findDefaultByRoomType(UUID roomTypeId);

    void update(RatePlan plan);
}
