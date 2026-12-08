package com.bookingplatform.search.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

/**
 * Tạo sẵn hai topic trước khi bộ lắng nghe khởi động, để không phải chờ Kafka
 * tự tạo topic.
 */
@TestConfiguration
public class KafkaTestTopics {

    @Bean
    KafkaAdmin.NewTopics searchTestTopics() {
        return new KafkaAdmin.NewTopics(
                TopicBuilder.name("property.events").partitions(1).replicas(1).build(),
                TopicBuilder.name("pricing.events").partitions(1).replicas(1).build());
    }
}
