package com.bookingplatform.search.support;

import org.springframework.test.context.DynamicPropertyRegistry;
// Nếu import dưới đây lỗi (Testcontainers 1.x), đổi thành: org.testcontainers.containers.KafkaContainer
import org.testcontainers.kafka.KafkaContainer;

/** MỘT container Kafka dùng chung cho mọi lớp test cần Kafka. */
public final class KafkaSupport {

    public static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

    static {
        KAFKA.start();
    }

    private KafkaSupport() {
    }

    public static void register(DynamicPropertyRegistry registry) {
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }
}
