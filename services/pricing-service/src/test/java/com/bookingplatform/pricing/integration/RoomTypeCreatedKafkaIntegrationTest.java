package com.bookingplatform.pricing.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
// Nếu import dưới đây lỗi (Testcontainers 1.x), đổi thành: org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Dùng Kafka thật: sự kiện RoomTypeCreated tạo rate plan mặc định với giá gốc
 * lấy từ sự kiện, ghi nhớ chủ,
 * và chỉ làm MỘT lần dù bị giao hai lần. Cần Docker đang chạy.
 */
@SpringBootTest(properties = { "app.pricing.price-changed.enabled=false", "app.outbox.publisher.enabled=false" })
@Testcontainers
class RoomTypeCreatedKafkaIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.0");

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    KafkaTemplate<String, String> kafka;

    private static String event(UUID eventId, String type, UUID roomTypeId, UUID propertyId, UUID hostId, long base) {
        return "{\"eventId\":\"" + eventId + "\",\"type\":\"" + type + "\",\"version\":1,"
                + "\"occurredAt\":\"" + Instant.now() + "\",\"aggregateId\":\"" + propertyId + "\","
                + "\"correlationId\":null,\"data\":{\"propertyId\":\"" + propertyId + "\","
                + (hostId == null ? "" : "\"hostId\":\"" + hostId + "\",")
                + "\"roomTypeId\":\"" + roomTypeId + "\",\"name\":\"Deluxe\",\"maxGuests\":2,"
                + "\"bedConfig\":\"1 giuong doi\",\"totalRooms\":6,\"basePriceMinor\":" + base
                + ",\"currency\":\"VND\"}}";
    }

    private int plans(UUID roomTypeId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM rate_plan WHERE room_type_id = ?", Integer.class,
                roomTypeId);
        return n == null ? 0 : n;
    }

    @Test
    void theEventCreatesTheDefaultPlanOnceEvenWhenDeliveredTwice() throws Exception {
        UUID roomType = UUID.randomUUID();
        UUID property = UUID.randomUUID();
        UUID host = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID sentinelRoomType = UUID.randomUUID();

        kafka.send("property.events", "cung-partition",
                event(eventId, "RoomTypeCreated", roomType, property, host, 1_200_000)).get();
        Awaitility.await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(plans(roomType)).isEqualTo(1));

        // Cùng eventId nhưng giá khác: phải bị bỏ qua hoàn toàn
        kafka.send("property.events", "cung-partition", event(eventId, "RoomTypeCreated", roomType, property, host, 99))
                .get();
        kafka.send("property.events", "cung-partition",
                event(UUID.randomUUID(), "RoomTypeCreated", sentinelRoomType, UUID.randomUUID(), null, 500_000)).get();
        Awaitility.await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(plans(sentinelRoomType)).isEqualTo(1));

        assertThat(plans(roomType)).isEqualTo(1);
        Long base = jdbc.queryForObject("SELECT base_amount_minor FROM rate_plan WHERE room_type_id = ?", Long.class,
                roomType);
        Boolean isDefault = jdbc.queryForObject("SELECT is_default FROM rate_plan WHERE room_type_id = ?",
                Boolean.class, roomType);
        UUID recordedHost = jdbc.queryForObject("SELECT host_id FROM room_type_owner WHERE room_type_id = ?",
                UUID.class, roomType);
        Integer pending = jdbc.queryForObject("SELECT count(*) FROM price_change_pending WHERE property_id = ?",
                Integer.class, property);
        Integer processed = jdbc.queryForObject("SELECT count(*) FROM processed_event WHERE event_id = ?",
                Integer.class, eventId);
        assertThat(base).as("giá gốc lấy từ sự kiện đầu, bản trùng không ghi đè").isEqualTo(1_200_000);
        assertThat(isDefault).isTrue();
        assertThat(recordedHost).isEqualTo(host);
        assertThat(pending).as("khách sạn được đánh dấu có giá đổi").isEqualTo(1);
        assertThat(processed).isEqualTo(1);
    }

    @Test
    void anOldEventWithoutHostIdCreatesThePlanButNoOwnerAndOtherTypesAreIgnored() throws Exception {
        UUID withoutHost = UUID.randomUUID();
        UUID ignored = UUID.randomUUID();

        kafka.send("property.events", "cung-partition",
                event(UUID.randomUUID(), "PropertyPublished", ignored, UUID.randomUUID(), UUID.randomUUID(), 1)).get();
        kafka.send("property.events", "cung-partition",
                event(UUID.randomUUID(), "RoomTypeCreated", withoutHost, UUID.randomUUID(), null, 750_000)).get();
        Awaitility.await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(plans(withoutHost)).isEqualTo(1));

        Integer owners = jdbc.queryForObject("SELECT count(*) FROM room_type_owner WHERE room_type_id = ?",
                Integer.class, withoutHost);
        assertThat(owners).as("sự kiện cũ không có hostId: chưa ghi chủ").isZero();
        assertThat(plans(ignored)).as("loại sự kiện khác bị bỏ qua").isZero();
    }
}
