package com.bookingplatform.search.support;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * MỘT container Elasticsearch dùng chung cho mọi lớp test (khởi động một lần,
 * mất khoảng nửa phút).
 * Mỗi lớp test dùng TÊN ALIAS RIÊNG (Namespace) nên các lớp không giẫm lên
 * nhau.
 *
 * Dùng GenericContainer với đúng image của docker-compose (9.1.0) thay vì
 * module riêng của Testcontainers,
 * để chắc chắn test chạy với đúng phiên bản máy chủ mà dự án dùng thật.
 */
public final class ElasticsearchSupport {

    public static final GenericContainer<?> ES = new GenericContainer<>(
            DockerImageName.parse("docker.elastic.co/elasticsearch/elasticsearch:9.1.0"))
            .withEnv("discovery.type", "single-node")
            .withEnv("xpack.security.enabled", "false")
            .withEnv("ingest.geoip.downloader.enabled", "false")
            .withEnv("ES_JAVA_OPTS", "-Xms512m -Xmx512m")
            .withExposedPorts(9200)
            .waitingFor(Wait.forHttp("/_cluster/health?wait_for_status=yellow&timeout=60s")
                    .forPort(9200).forStatusCode(200).withStartupTimeout(Duration.ofMinutes(4)));

    static {
        ES.start();
    }

    private ElasticsearchSupport() {
    }

    public record Namespace(String readAlias, String writeAlias, String signalsIndex) {
    }

    public static Namespace newNamespace() {
        String id = Long.toHexString(ThreadLocalRandom.current().nextLong() & 0xffffffffL);
        return new Namespace("p" + id, "p" + id + "_write", "s" + id + "_signals");
    }

    public static String uri() {
        return "http://" + ES.getHost() + ":" + ES.getMappedPort(9200);
    }

    public static void register(DynamicPropertyRegistry registry, Namespace ns) {
        registry.add("app.search.elasticsearch-uri", ElasticsearchSupport::uri);
        registry.add("app.search.read-alias", ns::readAlias);
        registry.add("app.search.write-alias", ns::writeAlias);
        registry.add("app.search.signals-index", ns::signalsIndex);
        registry.add("app.search.write-targets-ttl", () -> "PT0.4S"); // ngắn để reindex trong test không phải chờ lâu
    }
}
