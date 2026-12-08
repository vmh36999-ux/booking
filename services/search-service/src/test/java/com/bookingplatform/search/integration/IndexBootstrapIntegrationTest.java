package com.bookingplatform.search.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.infrastructure.elasticsearch.EsHttp;
import com.bookingplatform.search.infrastructure.elasticsearch.EsIndexBootstrap;
import com.bookingplatform.search.support.ElasticsearchSupport;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Tạo index và alias lúc khởi động, với Elasticsearch THẬT (image 9.1.0). Cần
 * Docker đang chạy.
 */
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class IndexBootstrapIntegrationTest {

    static final ElasticsearchSupport.Namespace NS = ElasticsearchSupport.newNamespace();

    @DynamicPropertySource
    static void elasticsearch(DynamicPropertyRegistry registry) {
        ElasticsearchSupport.register(registry, NS);
    }

    @Autowired
    EsIndexBootstrap bootstrap;

    @Autowired
    EsHttp http;

    @Autowired
    SearchProperties properties;

    @Test
    void startupCreatesTheFirstIndexWithBothAliases() {
        assertThat(bootstrap.indicesOf(NS.readAlias())).containsExactly(NS.readAlias() + "_v1");
        assertThat(bootstrap.indicesOf(NS.writeAlias())).containsExactly(NS.readAlias() + "_v1");
    }

    @Test
    void ensureCanBeCalledAgainAndAgainWithoutChangingAnything() {
        bootstrap.ensure();
        bootstrap.ensure();
        bootstrap.ensure();

        assertThat(bootstrap.indicesOf(NS.readAlias())).containsExactly(NS.readAlias() + "_v1");
        assertThat(bootstrap.indicesOf(NS.writeAlias())).containsExactly(NS.readAlias() + "_v1");
    }

    @Test
    void theSignalsIndexExists() {
        assertThat(http.send(HttpMethod.GET, "/" + NS.signalsIndex()).ok()).isTrue();
    }

    @Test
    void theMappingHasAGeoPointLocationAndTheFieldsOfThePlan() {
        String mapping = http.send(HttpMethod.GET, "/" + NS.readAlias() + "/_mapping").body();

        assertThat(mapping).contains("\"type\":\"geo_point\"");
        for (String field : List.of("name", "city", "location", "amenities", "price_from", "rating", "review_count",
                "max_guests")) {
            assertThat(mapping).as("mapping thiếu trường " + field).contains("\"" + field + "\"");
        }
    }

    @Test
    void deletedDocumentsKeepTheirVersionForTenMinutesSoLateEventsCannotResurrectThem() {
        String settings = http.send(HttpMethod.GET, "/" + NS.readAlias() + "_v1/_settings").body();

        assertThat(settings).contains("\"gc_deletes\":\"10m\"");
    }

    @Test
    void theMappingIsStrictSoAMisspelledFieldIsRejectedInsteadOfSilentlyCreated() {
        EsHttp.Response response = http.send(HttpMethod.PUT, "/" + NS.readAlias() + "_v1/_doc/x1",
                Map.of("name", "A", "city", "B", "truong_la", "oops"));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body()).contains("strict_dynamic_mapping_exception");
    }

    @Test
    void anOutOfRangeLatitudeIsRejectedByTheGeoPointType() {
        EsHttp.Response response = http.send(HttpMethod.PUT, "/" + NS.readAlias() + "_v1/_doc/x2",
                Map.of("name", "A", "location", Map.of("lat", 200.0, "lon", 108.0)));

        assertThat(response.status()).isEqualTo(400);
    }

    @Test
    void theAnalyzerFoldsVietnameseDiacriticsSoSearchingWithoutAccentsWorks() {
        EsHttp.Response response = http.send(HttpMethod.POST, "/" + NS.readAlias() + "_v1/_analyze",
                Map.of("analyzer", "vi_text", "text", "Đà Nẵng"));

        assertThat(response.ok()).isTrue();
        assertThat(response.body()).contains("\"token\":\"da\"").contains("\"token\":\"nang\"");
    }

    @Test
    void severalInstancesStartingAtTheSameTimeCreateOneIndexWithoutErrors() throws Exception {
        String suffix = Long.toHexString(System.nanoTime() & 0xffffffffL);
        SearchProperties racing = new SearchProperties(ElasticsearchSupport.uri(), "race" + suffix,
                "race" + suffix + "_write",
                "race" + suffix + "_signals", Duration.ofSeconds(1));
        EsIndexBootstrap racer = new EsIndexBootstrap(http, racing);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Callable<Boolean> job = () -> {
                racer.ensure();
                return true;
            };
            futures.add(pool.submit(job));
        }
        for (Future<Boolean> future : futures) {
            assertThat(future.get(60, TimeUnit.SECONDS)).isTrue();
        }
        pool.shutdown();

        assertThat(racer.indicesOf(racing.readAlias())).containsExactly("race" + suffix + "_v1");
        assertThat(racer.indicesOf(racing.writeAlias())).containsExactly("race" + suffix + "_v1");
    }
}
