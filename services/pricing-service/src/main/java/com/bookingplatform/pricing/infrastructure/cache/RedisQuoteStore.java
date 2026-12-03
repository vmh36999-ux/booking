package com.bookingplatform.pricing.infrastructure.cache;

import com.bookingplatform.pricing.domain.model.Quote;
import com.bookingplatform.pricing.domain.port.QuoteStore;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Giữ báo giá trong Redis dạng JSON, với TTL (thời gian sống).
 * Hết TTL thì Redis TỰ XÓA khóa: không cần job dọn dẹp. Báo giá đã chốt thì
 * không sửa, chỉ ghi một lần.
 */
@Component
public class RedisQuoteStore implements QuoteStore {

    private static final String PREFIX = "pricing:quote:";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisQuoteStore(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void save(Quote quote, Duration ttl) {
        redis.opsForValue().set(PREFIX + quote.quoteId(), objectMapper.writeValueAsString(quote), ttl);
    }

    @Override
    public Optional<Quote> find(UUID quoteId) {
        String json = redis.opsForValue().get(PREFIX + quoteId);
        return json == null ? Optional.empty() : Optional.of(objectMapper.readValue(json, Quote.class));
    }
}
