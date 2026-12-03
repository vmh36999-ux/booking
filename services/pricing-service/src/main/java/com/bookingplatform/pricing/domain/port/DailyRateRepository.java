package com.bookingplatform.pricing.domain.port;

import com.bookingplatform.pricing.domain.model.DailyRate;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public interface DailyRateRepository {

    /**
     * Giá riêng của các đêm trong [from, to). Đêm nào không có giá riêng thì không
     * có trong kết quả.
     */
    Map<LocalDate, Long> findAmounts(UUID ratePlanId, LocalDate from, LocalDate to);

    /**
     * Đặt cùng một giá cho mọi đêm trong [from, to). Đêm đã có thì ghi đè. Trả về
     * số đêm.
     */
    int upsertRange(UUID ratePlanId, LocalDate from, LocalDate to, long amountMinor);

    /**
     * Xóa giá riêng của các đêm trong [from, to) (trở về giá gốc). Trả về số đêm đã
     * xóa.
     */
    int deleteRange(UUID ratePlanId, LocalDate from, LocalDate to);

    List<DailyRate> list(UUID ratePlanId, LocalDate from, LocalDate to);
}
