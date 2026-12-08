package com.bookingplatform.search.integration;

import static com.bookingplatform.search.support.IndexTestData.at;
import static com.bookingplatform.search.support.IndexTestData.snapshot;
import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.search.application.usecase.IndexProperty;
import com.bookingplatform.search.domain.port.IndexAdmin;
import com.bookingplatform.search.support.ElasticsearchSupport;
import com.bookingplatform.search.support.TestJwtConfig;
import com.bookingplatform.search.support.TestJwtSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * API quản trị index qua HTTP thật với Elasticsearch thật. Token do test tự ký.
 * Cần Docker đang chạy.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "spring.kafka.listener.auto-startup=false")
@Import(TestJwtConfig.class)
class AdminApiIntegrationTest {

    private static final String ADMIN = "/api/v1/admin/search";

    static final ElasticsearchSupport.Namespace NS = ElasticsearchSupport.newNamespace();

    @DynamicPropertySource
    static void elasticsearch(DynamicPropertyRegistry registry) {
        ElasticsearchSupport.register(registry, NS);
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    IndexProperty indexProperty;

    @Autowired
    IndexAdmin admin;

    private final HttpClient http = HttpClient.newHttpClient();

    private HttpResponse<String> call(String method, String path, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        builder.method(method, HttpRequest.BodyPublishers.noBody());
        return http.send(builder.build(), BodyHandlers.ofString());
    }

    private static String admin() {
        return TestJwtSupport.token(UUID.randomUUID(), "ADMIN");
    }

    @Test
    void anAdminSeesWhichIndexTheAliasesPointTo() throws Exception {
        HttpResponse<String> response = call("GET", ADMIN + "/index", admin());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"readAlias\":\"" + NS.readAlias() + "\"")
                .contains("\"writeAlias\":\"" + NS.writeAlias() + "\"").contains(NS.readAlias() + "_v");
    }

    @Test
    void anAdminCanSearchAndFetchAPropertyFromTheIndex() throws Exception {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Admin Visible Hotel", "Da Nang", 1_200_000), at(0));
        admin.refresh();

        HttpResponse<String> search = call("GET", ADMIN + "/properties?q=Visible&size=5", admin());
        HttpResponse<String> one = call("GET", ADMIN + "/properties/" + id, admin());

        assertThat(search.statusCode()).isEqualTo(200);
        assertThat(search.body()).contains(id.toString()).contains("Admin Visible Hotel")
                .contains("\"priceFromMinor\":1200000");
        assertThat(one.statusCode()).isEqualTo(200);
        assertThat(one.body()).contains("\"name\":\"Admin Visible Hotel\"").contains("\"price_from\":1200000");
    }

    @Test
    void aPropertyThatIsNotIndexedReturns404() throws Exception {
        HttpResponse<String> response = call("GET", ADMIN + "/properties/" + UUID.randomUUID(), admin());

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("PROPERTY_NOT_INDEXED");
    }

    @Test
    void anAdminCanReindexThroughTheApi() throws Exception {
        UUID id = UUID.randomUUID();
        indexProperty.handle(snapshot(id, "Survives Reindex Hotel", "Hue", 500_000), at(0));

        HttpResponse<String> reindex = call("POST", ADMIN + "/reindex", admin());

        assertThat(reindex.statusCode()).isEqualTo(200);
        assertThat(reindex.body()).contains("\"fromIndex\"").contains("\"toIndex\"").contains("\"copied\"");
        assertThat(call("GET", ADMIN + "/properties/" + id, admin()).statusCode()).as("khách sạn vẫn còn sau reindex")
                .isEqualTo(200);
    }

    @Test
    void onlyAdminMayUseTheAdminApi() throws Exception {
        String path = ADMIN + "/index";

        assertThat(call("GET", path, null).statusCode()).isEqualTo(401);
        assertThat(call("GET", path, TestJwtSupport.token(UUID.randomUUID(), "GUEST")).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, TestJwtSupport.token(UUID.randomUUID(), "HOST")).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, TestJwtSupport.token(UUID.randomUUID(), "SERVICE")).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, admin()).statusCode()).isEqualTo(200);
        assertThat(call("POST", ADMIN + "/reindex", null).statusCode()).isEqualTo(401);
    }

    @Test
    void thePublicSearchPathIsNotCoveredByTheAdminRule() throws Exception {
        HttpResponse<String> response = call("GET", "/api/v1/search/chua-co", null);

        assertThat(response.statusCode()).as("công khai: không bị 401 hay 403 (tuần 9 mới có nội dung)").isNotIn(401,
                403);
    }
}
