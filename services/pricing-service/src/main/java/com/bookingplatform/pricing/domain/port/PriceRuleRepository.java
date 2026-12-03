package com.bookingplatform.pricing.domain.port;

import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PriceRuleRepository {

    PriceRuleDefinition insert(PriceRuleDefinition rule);

    /**
     * Theo thứ tự ưu tiên, bằng nhau thì theo thứ tự tạo: kết quả luôn ổn định giữa
     * các lần gọi.
     */
    List<PriceRuleDefinition> findByRatePlan(UUID ratePlanId);

    Optional<PriceRuleDefinition> findById(UUID id);

    boolean delete(UUID id);
}
