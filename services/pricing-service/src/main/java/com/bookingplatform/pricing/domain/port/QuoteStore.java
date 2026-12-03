package com.bookingplatform.pricing.domain.port;

import com.bookingplatform.pricing.domain.model.Quote;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** Nơi giữ báo giá tạm thời: tự biến mất sau "ttl". */
public interface QuoteStore {

    void save(Quote quote, Duration ttl);

    /**
     * Rỗng nếu chưa từng có hoặc đã hết hạn (hai trường hợp này không phân biệt
     * được và không cần phân biệt).
     */
    Optional<Quote> find(UUID quoteId);
}
