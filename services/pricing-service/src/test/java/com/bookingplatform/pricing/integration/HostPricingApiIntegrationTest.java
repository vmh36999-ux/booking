package com.bookingplatform.pricing.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.pricing.application.usecase.InitializePricing;
import com.bookingplatform.pricing.support.TestJwtConfig;
import com.bookingplatform.pricing.support.TestJwtSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
// Nếu import dưới đây lỗi (Testcontainers 1.x), đổi thành: org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * API host: rate plan, giá theo ngày, quy tắc giá, phân quyền theo chủ loại
 * phòng. Postgres thật. Cần Docker đang chạy.
 * Không cần Redis (không gọi báo giá). Job phát PriceChanged bị tắt.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.pricing.price-changed.enabled=false", "app.outbox.publisher.enabled=false" })
@Import(TestJwtConfig.class)
@Testcontainers
class HostPricingApiIntegrationTest {

    private static final String HOST_API = "/api/v1/host/pricing";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    InitializePricing initializePricing;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient http = HttpClient.newHttpClient();
    private final LocalDate day0 = LocalDate.now(ZoneOffset.UTC).plusDays(20);

    private HttpResponse<String> call(String method, String path, String token, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        builder.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return http.send(builder.build(), BodyHandlers.ofString());
    }

    private static String extract(String json, String field) {
        Matcher m = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
        assertThat(m.find()).as("phản hồi phải có trường " + field + ": " + json).isTrue();
        return m.group(1);
    }

    private static String hostToken(UUID host) {
        return TestJwtSupport.token(host, "HOST");
    }

    private UUID roomTypeOwnedBy(UUID host) {
        UUID roomType = UUID.randomUUID();
        initializePricing.handle(UUID.randomUUID(), roomType, UUID.randomUUID(), host, 1_000_000L, "VND");
        return roomType;
    }

    private String planOf(UUID host, UUID roomType) throws Exception {
        return extract(call("GET", HOST_API + "/room-types/" + roomType + "/rate-plans", hostToken(host), null).body(),
                "id");
    }

    private String dailyBody(LocalDate from, LocalDate to, long amount) {
        return "{\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"amountMinor\":" + amount + "}";
    }

    private long baseOf(String planId) {
        Long base = jdbc.queryForObject("SELECT base_amount_minor FROM rate_plan WHERE id = ?::uuid", Long.class,
                planId);
        return base == null ? -1 : base;
    }

    // ----------------------------------------------------------------- rate plan

    @Test
    void aFreshRoomTypeHasADefaultPlanWithTheBasePriceFromTheEvent() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);

        HttpResponse<String> response = call("GET", HOST_API + "/room-types/" + roomType + "/rate-plans",
                hostToken(host), null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"name\":\"Standard\"").contains("\"baseAmountMinor\":1000000")
                .contains("\"isDefault\":true").contains("\"cancellationPolicy\":\"FLEXIBLE\"")
                .contains("\"currency\":\"VND\"");
    }

    @Test
    void hostAddsAnExtraPlanAndEditsIt() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);
        String create = "{\"name\":\"Linh hoat\",\"baseAmountMinor\":1200000,\"cancellationPolicy\":\"MODERATE\"}";

        HttpResponse<String> created = call("POST", HOST_API + "/room-types/" + roomType + "/rate-plans",
                hostToken(host), create);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("\"isDefault\":false").contains("\"refundPercentAfterDeadline\":50");
        String planId = extract(created.body(), "id");

        String edit = "{\"name\":\"Linh hoat 2\",\"baseAmountMinor\":1300000,\"cancellationPolicy\":\"STRICT\"}";
        HttpResponse<String> edited = call("PUT", HOST_API + "/rate-plans/" + planId, hostToken(host), edit);

        assertThat(edited.statusCode()).isEqualTo(200);
        assertThat(edited.body()).contains("\"name\":\"Linh hoat 2\"").contains("\"cancellationPolicy\":\"STRICT\"");
        assertThat(baseOf(planId)).isEqualTo(1_300_000);
    }

    // ----------------------------------------------------------------- giá theo
    // ngày

    @Test
    void hostSetsListsAndClearsDailyRatesAndTheEndDateIsNotIncluded() throws Exception {
        UUID host = UUID.randomUUID();
        String plan = planOf(host, roomTypeOwnedBy(host));
        String path = HOST_API + "/rate-plans/" + plan + "/daily-rates";

        HttpResponse<String> set = call("PUT", path, hostToken(host), dailyBody(day0, day0.plusDays(3), 1_500_000));
        assertThat(set.statusCode()).isEqualTo(200);
        assertThat(set.body()).contains("\"nights\":3");

        String query = "?from=" + day0 + "&to=" + day0.plusDays(5);
        HttpResponse<String> listed = call("GET", path + query, hostToken(host), null);
        assertThat(listed.body()).contains(day0.toString()).contains(day0.plusDays(2).toString())
                .as("ngày 'to' không tính").doesNotContain(day0.plusDays(3).toString());

        HttpResponse<String> cleared = call("DELETE", path + "?from=" + day0 + "&to=" + day0.plusDays(2),
                hostToken(host), null);
        assertThat(cleared.body()).contains("\"cleared\":2");
        assertThat(call("GET", path + query, hostToken(host), null).body()).contains(day0.plusDays(2).toString())
                .doesNotContain(day0.toString());
    }

    @Test
    void settingTheRateAgainOverwritesTheEarlierPriceOfThoseNights() throws Exception {
        UUID host = UUID.randomUUID();
        String plan = planOf(host, roomTypeOwnedBy(host));
        String path = HOST_API + "/rate-plans/" + plan + "/daily-rates";
        call("PUT", path, hostToken(host), dailyBody(day0, day0.plusDays(3), 1_500_000));

        call("PUT", path, hostToken(host), dailyBody(day0.plusDays(1), day0.plusDays(2), 2_000_000));

        Long middle = jdbc.queryForObject(
                "SELECT amount_minor FROM daily_rate WHERE rate_plan_id = ?::uuid AND night = ?",
                Long.class, plan, day0.plusDays(1));
        Long first = jdbc.queryForObject(
                "SELECT amount_minor FROM daily_rate WHERE rate_plan_id = ?::uuid AND night = ?",
                Long.class, plan, day0);
        Integer rows = jdbc.queryForObject("SELECT count(*) FROM daily_rate WHERE rate_plan_id = ?::uuid",
                Integer.class, plan);
        assertThat(middle).isEqualTo(2_000_000);
        assertThat(first).isEqualTo(1_500_000);
        assertThat(rows).as("không tạo dòng trùng").isEqualTo(3);
    }

    @Test
    void pastDatesEmptyAndHugeRangesAreRejected() throws Exception {
        UUID host = UUID.randomUUID();
        String plan = planOf(host, roomTypeOwnedBy(host));
        String path = HOST_API + "/rate-plans/" + plan + "/daily-rates";
        LocalDate yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1);

        HttpResponse<String> past = call("PUT", path, hostToken(host), dailyBody(yesterday, yesterday.plusDays(3), 1));
        HttpResponse<String> empty = call("PUT", path, hostToken(host), dailyBody(day0, day0, 1));
        HttpResponse<String> huge = call("PUT", path, hostToken(host), dailyBody(day0, day0.plusDays(400), 1));
        HttpResponse<String> negative = call("PUT", path, hostToken(host), dailyBody(day0, day0.plusDays(2), -5));

        assertThat(past.statusCode()).isEqualTo(400);
        assertThat(past.body()).contains("INVALID_RANGE");
        assertThat(empty.statusCode()).isEqualTo(400);
        assertThat(huge.statusCode()).isEqualTo(400);
        assertThat(negative.statusCode()).isEqualTo(400);
        assertThat(negative.body()).contains("VALIDATION_ERROR");
    }

    // ----------------------------------------------------------------- phân quyền

    @Test
    void anotherHostGets403OnEveryWriteAndNothingChanges() throws Exception {
        UUID owner = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(owner);
        String plan = planOf(owner, roomType);
        String intruder = hostToken(UUID.randomUUID());

        HttpResponse<String> update = call("PUT", HOST_API + "/rate-plans/" + plan, intruder,
                "{\"name\":\"Hack\",\"baseAmountMinor\":1,\"cancellationPolicy\":\"STRICT\"}");
        HttpResponse<String> daily = call("PUT", HOST_API + "/rate-plans/" + plan + "/daily-rates", intruder,
                dailyBody(day0, day0.plusDays(2), 1));
        HttpResponse<String> rule = call("POST", HOST_API + "/rate-plans/" + plan + "/rules", intruder,
                "{\"type\":\"WEEKEND\",\"priority\":1,\"percentBasisPoints\":2000}");
        HttpResponse<String> create = call("POST", HOST_API + "/room-types/" + roomType + "/rate-plans", intruder,
                "{\"name\":\"X\",\"baseAmountMinor\":1,\"cancellationPolicy\":\"FLEXIBLE\"}");
        HttpResponse<String> list = call("GET", HOST_API + "/room-types/" + roomType + "/rate-plans", intruder, null);

        for (HttpResponse<String> response : java.util.List.of(update, daily, rule, create, list)) {
            assertThat(response.statusCode()).isEqualTo(403);
            assertThat(response.body()).contains("NOT_ROOM_TYPE_OWNER");
        }
        assertThat(baseOf(plan)).isEqualTo(1_000_000);
    }

    @Test
    void anUnknownRatePlanOrRoomTypeReturns404() throws Exception {
        String token = hostToken(UUID.randomUUID());

        HttpResponse<String> plan = call("PUT", HOST_API + "/rate-plans/" + UUID.randomUUID(), token,
                "{\"name\":\"X\",\"baseAmountMinor\":1,\"cancellationPolicy\":\"FLEXIBLE\"}");
        HttpResponse<String> roomType = call("GET", HOST_API + "/room-types/" + UUID.randomUUID() + "/rate-plans",
                token, null);

        assertThat(plan.statusCode()).isEqualTo(404);
        assertThat(plan.body()).contains("RATE_PLAN_NOT_FOUND");
        assertThat(roomType.statusCode()).isEqualTo(404);
        assertThat(roomType.body()).contains("ROOM_TYPE_NOT_FOUND");
    }

    @Test
    void onlyTheHostRoleMayUseTheHostApi() throws Exception {
        UUID host = UUID.randomUUID();
        String path = HOST_API + "/room-types/" + roomTypeOwnedBy(host) + "/rate-plans";

        assertThat(call("GET", path, null, null).statusCode()).isEqualTo(401);
        assertThat(call("GET", path, TestJwtSupport.token(host, "GUEST"), null).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, TestJwtSupport.token(host, "ADMIN"), null).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, hostToken(host), null).statusCode()).isEqualTo(200);
    }

    // ----------------------------------------------------------------- quy tắc giá

    @Test
    void rulesAreListedInPriorityOrderAndCanBeDeleted() throws Exception {
        UUID host = UUID.randomUUID();
        String plan = planOf(host, roomTypeOwnedBy(host));
        String path = HOST_API + "/rate-plans/" + plan + "/rules";
        call("POST", path, hostToken(host), "{\"type\":\"WEEKEND\",\"priority\":30,\"percentBasisPoints\":1000}");
        call("POST", path, hostToken(host), "{\"type\":\"WEEKEND\",\"priority\":10,\"percentBasisPoints\":2000}");
        HttpResponse<String> third = call("POST", path, hostToken(host),
                "{\"type\":\"WEEKEND\",\"priority\":20,\"percentBasisPoints\":1500}");
        String thirdId = extract(third.body(), "id");

        HttpResponse<String> listed = call("GET", path, hostToken(host), null);
        String body = listed.body();
        assertThat(body.indexOf("\"priority\":10")).isLessThan(body.indexOf("\"priority\":20"));
        assertThat(body.indexOf("\"priority\":20")).isLessThan(body.indexOf("\"priority\":30"));

        assertThat(call("DELETE", path + "/" + thirdId, hostToken(host), null).statusCode()).isEqualTo(204);
        assertThat(call("GET", path, hostToken(host), null).body()).doesNotContain("\"priority\":20");
    }

    @Test
    void aRuleOfAnotherPlanCannotBeDeletedThroughMyPlan() throws Exception {
        UUID host = UUID.randomUUID();
        String myPlan = planOf(host, roomTypeOwnedBy(host));
        UUID otherHost = UUID.randomUUID();
        String otherPlan = planOf(otherHost, roomTypeOwnedBy(otherHost));
        HttpResponse<String> otherRule = call("POST", HOST_API + "/rate-plans/" + otherPlan + "/rules",
                hostToken(otherHost),
                "{\"type\":\"WEEKEND\",\"priority\":10,\"percentBasisPoints\":2000}");
        String otherRuleId = extract(otherRule.body(), "id");

        HttpResponse<String> response = call("DELETE", HOST_API + "/rate-plans/" + myPlan + "/rules/" + otherRuleId,
                hostToken(host), null);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(call("GET", HOST_API + "/rate-plans/" + otherPlan + "/rules", hostToken(otherHost), null).body())
                .contains(otherRuleId);
    }

    @Test
    void invalidRulesReturn400() throws Exception {
        UUID host = UUID.randomUUID();
        String path = HOST_API + "/rate-plans/" + planOf(host, roomTypeOwnedBy(host)) + "/rules";
        String token = hostToken(host);

        assertThat(call("POST", path, token, "{\"type\":\"SEASON\",\"priority\":10,\"percentBasisPoints\":5000}")
                .statusCode())
                .as("mùa thiếu ngày").isEqualTo(400);
        assertThat(call("POST", path, token,
                "{\"type\":\"LONG_STAY\",\"priority\":10,\"percentBasisPoints\":1000,\"minNights\":1}").statusCode())
                .as("ở lâu cần tối thiểu 2 đêm").isEqualTo(400);
        assertThat(call("POST", path, token,
                "{\"type\":\"WEEKEND\",\"priority\":10,\"percentBasisPoints\":2000,\"minNights\":3}").statusCode())
                .as("cuối tuần không dùng minNights").isEqualTo(400);
        assertThat(call("POST", path, token, "{\"type\":\"WEEKEND\",\"priority\":5000,\"percentBasisPoints\":2000}")
                .statusCode())
                .as("ưu tiên ngoài 0 đến 1000").isEqualTo(400);
        HttpResponse<String> badEnum = call("POST", path, token,
                "{\"type\":\"KHONG_CO\",\"priority\":10,\"percentBasisPoints\":2000}");
        assertThat(badEnum.statusCode()).isEqualTo(400);
        HttpResponse<String> missing = call("POST", path, token, "{\"type\":\"WEEKEND\"}");
        assertThat(missing.statusCode()).isEqualTo(400);
        assertThat(missing.body()).contains("VALIDATION_ERROR");
    }

    @Test
    void theDatabaseItselfRejectsMalformedRulesEvenIfTheCodeIsBypassed() throws Exception {
        UUID host = UUID.randomUUID();
        String plan = planOf(host, roomTypeOwnedBy(host));

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO price_rule (id, rate_plan_id, type, priority, percent_basis_points) VALUES (gen_random_uuid(), ?::uuid, 'SEASON', 10, 5000)",
                plan)).as("SEASON thiếu ngày").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO price_rule (id, rate_plan_id, type, priority, percent_basis_points, min_nights) VALUES (gen_random_uuid(), ?::uuid, 'LONG_STAY', 10, 1000, 1)",
                plan)).as("LONG_STAY dưới 2 đêm").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO price_rule (id, rate_plan_id, type, priority, percent_basis_points) VALUES (gen_random_uuid(), ?::uuid, 'WEEKEND', 10, -10000)",
                plan)).as("giảm 100%").isInstanceOf(DataIntegrityViolationException.class);
    }
}
