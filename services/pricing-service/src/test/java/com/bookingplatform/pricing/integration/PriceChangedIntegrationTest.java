package com.bookingplatform.pricing.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.pricing.application.usecase.HostRatePlans;
import com.bookingplatform.pricing.application.usecase.InitializePricing;
import com.bookingplatform.pricing.application.usecase.PublishPriceChanges;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
// Nếu import dưới đây lỗi (Testcontainers 1.x), đổi thành: org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * PriceChanged GOM THEO KHÁCH SẠN, với Postgres thật. Gọi thẳng use case
 * PublishPriceChanges (không chờ job) và kiểm tra
 * bảng outbox. Outbox publisher bị tắt nên các dòng nằm yên trong bảng để đếm.
 * Cần Docker đang chạy.
 */
@SpringBootTest(properties = { "app.pricing.price-changed.enabled=false", "app.outbox.publisher.enabled=false" })
@Testcontainers
class PriceChangedIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired
    InitializePricing initializePricing;

    @Autowired
    HostRatePlans hostRatePlans;

    @Autowired
    PublishPriceChanges publishPriceChanges;

    @Autowired
    PriceChangeTracker tracker;

    @Autowired
    JdbcTemplate jdbc;

    private final LocalDate day0 = LocalDate.now(ZoneOffset.UTC).plusDays(20);

    /**
     * Tạo một khách sạn có một loại phòng (giá gốc "base"). Trả về {propertyId,
     * roomTypeId, hostId}.
     */
    private UUID[] newProperty(long base) {
        UUID property = UUID.randomUUID();
        UUID roomType = UUID.randomUUID();
        UUID host = UUID.randomUUID();
        initializePricing.handle(UUID.randomUUID(), roomType, property, host, base, "VND");
        return new UUID[] { property, roomType, host };
    }

    private UUID defaultPlan(UUID roomType) {
        return jdbc.queryForObject("SELECT id FROM rate_plan WHERE room_type_id = ? AND is_default", UUID.class,
                roomType);
    }

    private int events(UUID property) {
        Integer n = jdbc.queryForObject(
                "SELECT count(*) FROM outbox WHERE aggregate_id = ? AND type = 'PriceChanged'", Integer.class,
                property);
        return n == null ? 0 : n;
    }

    /**
     * Postgres in JSONB có thêm dấu cách sau dấu hai chấm, nên bỏ hết khoảng trắng
     * để so sánh gọn.
     */
    private String lastPayload(UUID property) {
        String text = jdbc
                .queryForObject("SELECT payload::text FROM outbox WHERE aggregate_id = ? AND type = 'PriceChanged' "
                        + "ORDER BY created_at DESC LIMIT 1", String.class, property);
        return text.replaceAll("\\s+", "");
    }

    private int pending(UUID property) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM price_change_pending WHERE property_id = ?",
                Integer.class, property);
        return n == null ? 0 : n;
    }

    @Test
    void manyChangesToOnePropertyBecomeOneEvent() {
        UUID[] p = newProperty(1_000_000);
        UUID plan = defaultPlan(p[1]);

        for (int i = 0; i < 5; i++) {
            hostRatePlans.setDailyRates(p[2], plan, day0.plusDays(i), day0.plusDays(i + 1), 900_000L + i);
        }
        hostRatePlans.update(p[2], plan, "Standard", 1_100_000, CancellationPolicy.FLEXIBLE);
        hostRatePlans.update(p[2], plan, "Standard", 1_200_000, CancellationPolicy.FLEXIBLE);
        assertThat(pending(p[0])).as("tất cả gom thành MỘT dòng chờ").isEqualTo(1);

        int published = publishPriceChanges.execute();

        assertThat(published).isGreaterThanOrEqualTo(1);
        assertThat(events(p[0])).as("7 lần đổi giá nhưng chỉ MỘT sự kiện").isEqualTo(1);
        assertThat(pending(p[0])).as("đã xóa dòng chờ").isZero();
        assertThat(publishPriceChanges.execute()).as("chạy lại: không còn gì").isZero();
        assertThat(events(p[0])).isEqualTo(1);
    }

    @Test
    void eachPropertyGetsItsOwnEvent() {
        UUID[] a = newProperty(1_000_000);
        UUID[] b = newProperty(2_000_000);

        publishPriceChanges.execute();

        assertThat(events(a[0])).isEqualTo(1);
        assertThat(events(b[0])).isEqualTo(1);
    }

    @Test
    void thePayloadCarriesTheLowestNightlyPriceAcrossPlansAndDailyRates() {
        UUID[] p = newProperty(1_000_000);
        hostRatePlans.create(p[2], p[1], "Re hon", 800_000, CancellationPolicy.NON_REFUNDABLE);
        UUID plan = defaultPlan(p[1]);
        hostRatePlans.setDailyRates(p[2], plan, day0, day0.plusDays(1), 600_000);

        publishPriceChanges.execute();

        String payload = lastPayload(p[0]);
        assertThat(payload).contains("\"priceFromMinor\":600000").contains("\"currency\":\"VND\"")
                .contains(p[0].toString());
    }

    @Test
    void aChangeAfterPublishingProducesANewEventWithTheNewPrice() {
        UUID[] p = newProperty(1_000_000);
        publishPriceChanges.execute();
        assertThat(events(p[0])).isEqualTo(1);

        hostRatePlans.update(p[2], defaultPlan(p[1]), "Standard", 700_000, CancellationPolicy.FLEXIBLE);
        publishPriceChanges.execute();

        assertThat(events(p[0])).isEqualTo(2);
        assertThat(lastPayload(p[0])).contains("700000");
    }

    @Test
    void aPropertyWithoutPlansProducesNothingButItsPendingRowIsCleared() {
        UUID ghost = UUID.randomUUID();
        tracker.markChanged(ghost, Instant.now());

        publishPriceChanges.execute();

        assertThat(events(ghost)).isZero();
        assertThat(pending(ghost)).isZero();
    }

    @Test
    void severalInstancesRunningAtTheSameTimeNeverPublishTheSamePropertyTwice() throws Exception {
        List<UUID> properties = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            properties.add(newProperty(1_000_000 + i)[0]);
        }
        int threads = 5;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<Integer> job = () -> {
                ready.countDown();
                go.await();
                return publishPriceChanges.execute();
            };
            futures.add(pool.submit(job));
        }
        ready.await();
        go.countDown();
        int total = 0;
        for (Future<Integer> future : futures) {
            total += future.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertThat(total).as("tổng số sự kiện phát ra đúng bằng số khách sạn").isEqualTo(20);
        for (UUID property : properties) {
            assertThat(events(property)).as("mỗi khách sạn đúng một sự kiện").isEqualTo(1);
        }
    }
}
