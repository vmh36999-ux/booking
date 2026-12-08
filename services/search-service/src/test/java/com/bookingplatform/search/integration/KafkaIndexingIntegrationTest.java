package com.bookingplatform.search.integration;

import static com.bookingplatform.search.support.IndexTestData.at;
import static com.bookingplatform.search.support.IndexTestData.priceChangedEventJson;
import static com.bookingplatform.search.support.IndexTestData.snapshot;
import static com.bookingplatform.search.support.IndexTestData.snapshotEventJson;
import static com.bookingplatform.search.support.IndexTestData.unpublishedEventJson;
import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.events.property.PropertySnapshot;
import com.bookingplatform.search.application.usecase.QueryIndex;
import com.bookingplatform.search.domain.exception.PropertyNotIndexedException;
import com.bookingplatform.search.support.ElasticsearchSupport;
import com.bookingplatform.search.support.KafkaSupport;
import com.bookingplatform.search.support.KafkaTestTopics;
import java.time.Duration;
import java.util.UUID;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Cả đường đi thật: sự kiện lên Kafka, bộ lắng nghe nhận, ghi vào
 * Elasticsearch. Cần Docker đang chạy.
 * "Đăng xong vài giây sau tìm thấy" và "gỡ đăng thì biến mất" của kế hoạch được
 * kiểm tra ở đây.
 */
@SpringBootTest
@Import(KafkaTestTopics.class)
class KafkaIndexingIntegrationTest {

    static final ElasticsearchSupport.Namespace NS = ElasticsearchSupport.newNamespace();

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        ElasticsearchSupport.register(registry, NS);
        KafkaSupport.register(registry);
    }

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    QueryIndex queryIndex;

    private void send(String topic, UUID key, String json) throws Exception {
        kafka.send(topic, key.toString(), json).get();
    }

    private boolean isIndexed(UUID id) {
        try {
            queryIndex.get(id);
            return true;
        } catch (PropertyNotIndexedException e) {
            return false;
        }
    }

    private String nameOf(UUID id) {
        return (String) queryIndex.get(id).get("name");
    }

    private void awaitIndexed(UUID id) {
        Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> isIndexed(id));
    }

    @Test
    void aPublishedPropertyAppearsInTheIndexAndAnUnpublishedOneDisappears() throws Exception {
        UUID id = UUID.randomUUID();
        PropertySnapshot s = snapshot(id, "Kafka Published Hotel", "Da Nang", 1_200_000);

        send("property.events", id, snapshotEventJson("PropertyPublished", s, at(0)));
        awaitIndexed(id);
        assertThat(nameOf(id)).isEqualTo("Kafka Published Hotel");

        send("property.events", id, unpublishedEventJson(id, at(10)));
        Awaitility.await().atMost(Duration.ofSeconds(60)).until(() -> !isIndexed(id));
    }

    @Test
    void aPriceChangedEventUpdatesThePrice() throws Exception {
        UUID id = UUID.randomUUID();
        send("property.events", id,
                snapshotEventJson("PropertyPublished", snapshot(id, "Kafka Price Hotel", "Hue", 1_200_000), at(0)));
        awaitIndexed(id);

        send("pricing.events", id, priceChangedEventJson(id, 850_000, at(10)));

        Awaitility.await().atMost(Duration.ofSeconds(60)).untilAsserted(
                () -> assertThat(((Number) queryIndex.get(id).get("price_from")).longValue()).isEqualTo(850_000L));
    }

    @Test
    void aPriceThatArrivesBeforeThePublicationIsStillUsed() throws Exception {
        UUID id = UUID.randomUUID();
        send("pricing.events", id, priceChangedEventJson(id, 640_000, at(5)));
        Thread.sleep(1500); // cho bộ lắng nghe giá xử lý trước

        send("property.events", id,
                snapshotEventJson("PropertyPublished", snapshot(id, "Kafka Order Hotel", "Hue", 1_200_000), at(10)));

        awaitIndexed(id);
        assertThat(((Number) queryIndex.get(id).get("price_from")).longValue()).isEqualTo(640_000L);
    }

    @Test
    void duplicateAndReorderedEventsAreHarmless() throws Exception {
        UUID id = UUID.randomUUID();
        UUID sentinel = UUID.randomUUID();
        send("property.events", id,
                snapshotEventJson("PropertyPublished", snapshot(id, "Name at 0", "Hue", 500_000), at(0)));
        send("property.events", id,
                snapshotEventJson("PropertyUpdated", snapshot(id, "Name at 20", "Hue", 500_000), at(20)));
        send("property.events", id,
                snapshotEventJson("PropertyPublished", snapshot(id, "Name at 0", "Hue", 500_000), at(0))); // trùng
        send("property.events", id,
                snapshotEventJson("PropertyUpdated", snapshot(id, "Name at 10 late", "Hue", 500_000), at(10))); // đảo
                                                                                                                // thứ
                                                                                                                // tự
        send("property.events", sentinel,
                snapshotEventJson("PropertyPublished", snapshot(sentinel, "Sentinel", "Hue", 1), at(0)));

        awaitIndexed(sentinel); // cột mốc xử lý xong nghĩa là các sự kiện trước đó đã xử lý
        assertThat(nameOf(id)).isEqualTo("Name at 20");
    }

    @Test
    void otherEventTypesOnTheTopicDoNotBlockTheQueue() throws Exception {
        UUID id = UUID.randomUUID();
        PropertySnapshot s = snapshot(id, "After Room Type Hotel", "Hue", 500_000);
        send("property.events", id, snapshotEventJson("RoomTypeCreated", s, at(0)));
        send("property.events", id, snapshotEventJson("PropertyPublished", s, at(1)));

        awaitIndexed(id);
    }
}
