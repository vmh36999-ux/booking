package com.bookingplatform.search.integration;

import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.port.SignalStore;
import java.util.concurrent.atomic.AtomicReference;

import static com.bookingplatform.search.support.IndexTestData.at;
import static com.bookingplatform.search.support.IndexTestData.snapshot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.search.application.usecase.IndexProperty;
import com.bookingplatform.search.application.usecase.QueryIndex;
import com.bookingplatform.search.application.usecase.RemoveProperty;
import com.bookingplatform.search.application.usecase.ReindexProperties;
import com.bookingplatform.search.application.usecase.UpdatePrice;
import com.bookingplatform.search.domain.exception.PropertyNotIndexedException;
import com.bookingplatform.search.domain.exception.ReindexInProgressException;
import com.bookingplatform.search.domain.model.IndexInfo;
import com.bookingplatform.search.domain.model.ReindexResult;
import com.bookingplatform.search.domain.port.IndexAdmin;
import com.bookingplatform.search.infrastructure.elasticsearch.EsHttp;
import com.bookingplatform.search.support.ElasticsearchSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Reindex KHÔNG DOWNTIME với Elasticsearch THẬT. Các bài chạy theo thứ tự vì
 * cùng dùng một index và mỗi lần reindex
 * tăng số phiên bản của index (v1, v2, v3...). Cần Docker đang chạy.
 */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ReindexIntegrationTest {

    static final ElasticsearchSupport.Namespace NS = ElasticsearchSupport.newNamespace();

    @DynamicPropertySource
    static void elasticsearch(DynamicPropertyRegistry registry) {
        ElasticsearchSupport.register(registry, NS);
    }

    @Autowired
    IndexProperty indexProperty;

    @Autowired
    RemoveProperty removeProperty;

    @Autowired
    UpdatePrice updatePrice;

    @Autowired
    QueryIndex queryIndex;

    @Autowired
    ReindexProperties reindexProperties;

    @Autowired
    IndexAdmin admin;

    @Autowired
    EsHttp http;

    @Autowired
    SignalStore signals;

    private final List<UUID> seeded = new ArrayList<>();

    private List<UUID> seed(int count, String prefix) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            UUID id = UUID.randomUUID();
            indexProperty.handle(snapshot(id, prefix + " " + i, "Da Nang", 1_000_000 + i), at(0));
            ids.add(id);
        }
        return ids;
    }

    private long total() {
        admin.refresh();
        return admin.info().documentCount();
    }

    private String nameOf(UUID id) {
        return (String) queryIndex.get(id).get("name");
    }

    private boolean isIndexed(UUID id) {
        try {
            queryIndex.get(id);
            return true;
        } catch (PropertyNotIndexedException e) {
            return false;
        }
    }

    @Test
    @Order(1)
    void reindexMovesEverythingToANewIndexAndSwapsTheAlias() {
        seeded.addAll(seed(200, "Alpha"));
        assertThat(total()).isEqualTo(200);
        assertThat(admin.info().readIndices()).containsExactly(NS.readAlias() + "_v1");

        ReindexResult result = reindexProperties.execute();

        assertThat(result.fromIndex()).isEqualTo(NS.readAlias() + "_v1");
        assertThat(result.toIndex()).isEqualTo(NS.readAlias() + "_v2");
        assertThat(result.copied()).isEqualTo(200);
        IndexInfo info = admin.info();
        assertThat(info.readIndices()).containsExactly(NS.readAlias() + "_v2");
        assertThat(info.writeIndices()).as("alias ghi cũng chỉ còn index mới").containsExactly(NS.readAlias() + "_v2");
        assertThat(info.documentCount()).isEqualTo(200);
        assertThat(http.send(HttpMethod.GET, "/" + NS.readAlias() + "_v1").status()).as("index cũ đã bị xóa")
                .isEqualTo(404);
    }

    @Test
    @Order(2)
    void documentsKeepTheirVersionsSoLateEventsAreStillIgnoredAfterAReindex() {
        UUID id = UUID.randomUUID();

        indexProperty.handle(
                snapshot(id, "Versioned at 10", "Hue", 500_000),
                at(10));

        // Version trước reindex
        long originalVersion = versionOf(id);

        reindexProperties.execute(); // v2 sang v3

        // Version sau reindex phải được bảo toàn
        long copiedVersion = versionOf(id);

        assertThat(copiedVersion)
                .as("_version phải được giữ nguyên sau reindex")
                .isEqualTo(originalVersion);

        // Gửi sự kiện cũ hơn
        indexProperty.handle(
                snapshot(id, "Late older update", "Hue", 500_000),
                at(5));

        assertThat(versionOf(id))
                .as("event cũ không được làm thay đổi _version")
                .isEqualTo(originalVersion);

        assertThat(nameOf(id))
                .as("sự kiện cũ đến sau reindex vẫn bị bỏ qua")
                .isEqualTo("Versioned at 10");

        // Gửi sự kiện mới hơn
        indexProperty.handle(
                snapshot(id, "Newer update", "Hue", 500_000),
                at(20));

        assertThat(nameOf(id)).isEqualTo("Newer update");

        assertThat(versionOf(id))
                .as("event mới phải cập nhật _version")
                .isGreaterThan(originalVersion);

        assertThat(admin.info().readIndices())
                .containsExactly(NS.readAlias() + "_v3");
    }

    @Test
    @Order(3)
    void queriesNeverFailOrComeBackEmptyWhileReindexing() throws Exception {
        long before = total();
        assertThat(before).isGreaterThanOrEqualTo(200);
        AtomicBoolean running = new AtomicBoolean(true);
        AtomicLong minimum = new AtomicLong(Long.MAX_VALUE);
        AtomicLong queries = new AtomicLong();
        List<String> failures = new ArrayList<>();
        Thread reader = new Thread(() -> {
            while (running.get()) {
                try {
                    long hits = queryIndex.search(null, null, 1).total();
                    minimum.accumulateAndGet(hits, Math::min);
                    queries.incrementAndGet();
                    Thread.sleep(15);
                } catch (InterruptedException e) {
                    return;
                } catch (RuntimeException e) {
                    synchronized (failures) {
                        failures.add(e.toString());
                    }
                }
            }
        });
        reader.start();

        reindexProperties.execute(); // chạy trong lúc đọc liên tục

        running.set(false);
        reader.join(10_000);
        assertThat(failures).as("không truy vấn nào bị lỗi trong lúc reindex").isEmpty();
        assertThat(queries.get()).as("đã truy vấn nhiều lần trong lúc reindex").isGreaterThan(0);
        assertThat(minimum.get()).as("không lần nào thấy index trống hoặc thiếu dữ liệu")
                .isGreaterThanOrEqualTo(before);
    }

    @Test
    @Order(4)
    void changesMadeWhileReindexingAreNotLost() throws Exception {
        List<UUID> base = seed(120, "Bravo");
        long before = total();
        List<UUID> toUnpublish = base.subList(0, 30);
        List<UUID> toRename = base.subList(30, 60);
        List<UUID> toReprice = base.subList(60, 90);
        List<UUID> brandNew = new ArrayList<>();
        AtomicReference<Throwable> writerFailure = new AtomicReference<>();
        for (int i = 0; i < 30; i++) {
            brandNew.add(UUID.randomUUID());
        }

        // Luồng ghi liên tục: đăng mới, gỡ, đổi tên, đổi giá. Mỗi thao tác cách nhau
        // 25ms nên kéo dài suốt lúc reindex.
        Thread writer = new Thread(() -> {
            try {
                int second = 1_000;

                for (int i = 0; i < 30; i++) {
                    indexProperty.handle(
                            snapshot(brandNew.get(i), "Brandnew " + i, "Hue", 777_000),
                            at(second++));

                    removeProperty.handle(toUnpublish.get(i), at(second++));

                    indexProperty.handle(
                            snapshot(toRename.get(i), "Renamed " + i, "Da Nang", 1_000_000),
                            at(second++));

                    updatePrice.handle(
                            new PriceChanged(toReprice.get(i), 123_000 + i, "VND", at(second)),
                            at(second++));

                    Thread.sleep(25);
                }
            } catch (Throwable e) {
                writerFailure.set(e);
            }
        });
        writer.start();
        Thread.sleep(150);

        ReindexResult result = reindexProperties.execute(); // chạy chồng lên luồng ghi

        writer.join(60_000);
        assertThat(writer.isAlive())
                .as("writer phải hoàn tất")
                .isFalse();

        assertThat(writerFailure.get())
                .as("writer không được gặp exception")
                .isNull();
        // Xác nhận nguồn giá độc lập đã lưu đúng.
        for (int i = 0; i < 30; i++) {
            var signal = signals.findPrice(toReprice.get(i))
                    .orElseThrow();

            assertThat(signal.priceFromMinor())
                    .as("SignalStore price của property " + i)
                    .isEqualTo(123_000L + i);
        }

        admin.refresh();
        admin.refresh();
        assertThat(result.toIndex()).endsWith("_v5");
        assertThat(admin.info().readIndices()).containsExactly(result.toIndex());
        assertThat(admin.info().documentCount()).as("+30 đăng mới, -30 gỡ").isEqualTo(before);
        for (UUID id : brandNew) {
            assertThat(isIndexed(id)).as("khách sạn đăng trong lúc reindex phải có mặt").isTrue();
        }
        for (UUID id : toUnpublish) {
            assertThat(isIndexed(id)).as("khách sạn gỡ trong lúc reindex không được xuất hiện lại").isFalse();
        }
        for (int i = 0; i < 30; i++) {
            assertThat(nameOf(toRename.get(i))).isEqualTo("Renamed " + i);
            Map<String, Object> doc = queryIndex.get(toReprice.get(i));
            assertThat(((Number) doc.get("price_from")).longValue()).isEqualTo(123_000L + i);
        }
    }

    @Test
    @Order(5)
    void aSecondReindexAtTheSameTimeIsRejectedBecauseTheNewIndexAlreadyExists() {
        String current = admin.info().readIndices().get(0);
        String blocker = NS.readAlias() + "_v" + (Long.parseLong(current.substring(current.lastIndexOf("_v") + 2)) + 1);
        http.send(HttpMethod.PUT, "/" + blocker); // giả lập lần reindex khác đang chạy

        assertThatThrownBy(() -> reindexProperties.execute()).isInstanceOf(ReindexInProgressException.class);

        http.send(HttpMethod.DELETE, "/" + blocker);
        assertThat(admin.info().readIndices()).as("lần bị từ chối không làm hỏng gì").containsExactly(current);
    }

    private long versionOf(UUID id) {
        var response = http.send(
                HttpMethod.GET,
                "/" + NS.readAlias() + "/_doc/" + id);

        assertThat(response.status())
                .as("document phải tồn tại khi đọc _version")
                .isEqualTo(200);

        Map<String, Object> body = http.json(response);
        return ((Number) body.get("_version")).longValue();
    }
}
