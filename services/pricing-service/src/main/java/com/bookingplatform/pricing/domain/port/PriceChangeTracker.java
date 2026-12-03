package com.bookingplatform.pricing.domain.port;

import com.bookingplatform.pricing.domain.model.PriceFrom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Theo dõi các khách sạn có giá đổi để GOM thành một sự kiện PriceChanged mỗi
 * khách sạn.
 */
public interface PriceChangeTracker {

    /** Đánh dấu khách sạn có giá đổi. Đánh dấu nhiều lần chỉ giữ MỘT dòng. */
    void markChanged(UUID propertyId, Instant now);

    /**
     * Lấy và KHÓA các khách sạn đang chờ. Bản service khác chạy cùng lúc sẽ bỏ qua
     * các dòng đang bị khóa.
     */
    List<UUID> lockPending(int limit);

    void clear(Collection<UUID> propertyIds);

    /**
     * Giá một đêm thấp nhất của khách sạn, tính từ ngày "from" trở đi. Rỗng nếu
     * khách sạn chưa có rate plan.
     */
    Optional<PriceFrom> priceFrom(UUID propertyId, LocalDate from);
}
