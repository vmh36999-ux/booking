package com.bookingplatform.pricing.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.pricing.application.usecase.CreateQuote;
import com.bookingplatform.pricing.application.usecase.GetQuote;
import com.bookingplatform.pricing.application.usecase.InitializePricing;
import com.bookingplatform.pricing.domain.exception.QuoteNotFoundException;
import com.bookingplatform.pricing.domain.model.Quote;
import com.bookingplatform.pricing.domain.model.QuoteCommand;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
// Nếu import dưới đây lỗi (Testcontainers 1.x), đổi thành: org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Báo giá hết hạn: dùng TTL NGẮN (2 giây) thay vì 15 phút để test không phải
 * chờ lâu, với Redis THẬT.
 * Hết hạn là việc của Redis (tự xóa khóa), không có job dọn dẹp nào để test.
 * Cần Docker đang chạy.
 */
@SpringBootTest(properties = {
        "app.pricing.quote-ttl=PT2S",
        "app.pricing.price-changed.enabled=false",
        "app.outbox.publisher.enabled=false" })
@Testcontainers
class QuoteExpiryIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Autowired
    CreateQuote createQuote;

    @Autowired
    GetQuote getQuote;

    @Autowired
    InitializePricing initializePricing;

    @Autowired
    StringRedisTemplate redis;

    private Quote newQuote() {
        UUID roomType = UUID.randomUUID();
        initializePricing.handle(UUID.randomUUID(), roomType, UUID.randomUUID(), UUID.randomUUID(), 1_000_000L, "VND");
        LocalDate checkIn = LocalDate.now(ZoneOffset.UTC).plusDays(10);
        return createQuote.execute(new QuoteCommand(roomType, null, checkIn, checkIn.plusDays(2), 1, null));
    }

    @Test
    void aQuoteIsReadableRightAfterItIsCreated() {
        Quote quote = newQuote();

        assertThat(getQuote.execute(quote.quoteId())).isEqualTo(quote);
    }

    @Test
    void aQuoteIsStoredInRedisWithTheConfiguredTtl() {
        Quote quote = newQuote();

        Long remainingMillis = redis.getExpire("pricing:quote:" + quote.quoteId(), TimeUnit.MILLISECONDS);

        assertThat(remainingMillis).as("còn tối đa 2 giây, và chưa hết hạn").isBetween(1L, 2_000L);
        assertThat(Duration.between(quote.createdAt(), quote.expiresAt())).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    void aQuoteDisappearsOnceItsTtlHasPassed() {
        Quote quote = newQuote();

        Awaitility.await().atMost(Duration.ofSeconds(15))
                .untilAsserted(() -> assertThatThrownBy(() -> getQuote.execute(quote.quoteId()))
                        .isInstanceOf(QuoteNotFoundException.class));

        assertThat(redis.hasKey("pricing:quote:" + quote.quoteId())).isFalse();
    }

    @Test
    void anExpiredQuoteDoesNotAffectOtherQuotes() {
        Quote shortLived = newQuote();
        Awaitility.await().atMost(Duration.ofSeconds(15))
                .untilAsserted(() -> assertThatThrownBy(() -> getQuote.execute(shortLived.quoteId()))
                        .isInstanceOf(QuoteNotFoundException.class));

        Quote fresh = newQuote();

        assertThat(getQuote.execute(fresh.quoteId()).quoteId()).isEqualTo(fresh.quoteId());
    }
}
