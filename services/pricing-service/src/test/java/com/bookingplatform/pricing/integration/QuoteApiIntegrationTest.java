package com.bookingplatform.pricing.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.pricing.application.usecase.InitializePricing;
import com.bookingplatform.pricing.support.TestJwtConfig;
import com.bookingplatform.pricing.support.TestJwtSupport;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
// Nếu import dưới đây lỗi (Testcontainers 1.x), đổi thành: org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Báo giá qua HTTP thật với Postgres và Redis thật. Giá và quy tắc do HOST đặt
 * bằng API host, rồi kiểm tra số tiền
 * trong báo giá. Cần Docker đang chạy. Job phát PriceChanged và outbox
 * publisher bị tắt (không cần Kafka).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.pricing.price-changed.enabled=false", "app.outbox.publisher.enabled=false" })
@Import(TestJwtConfig.class)
@Testcontainers
class QuoteApiIntegrationTest {

    private static final String QUOTES = "/api/v1/pricing/quotes";
    private static final String HOST_API = "/api/v1/host/pricing";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>(DockerImageName.parse("redis:7"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void containers(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    InitializePricing initializePricing;

    private final HttpClient http = HttpClient.newHttpClient();
    private final LocalDate today = LocalDate.now(ZoneOffset.UTC);
    /** Một ngày thứ Hai trong tương lai gần: để biết chắc đêm nào là cuối tuần. */
    private final LocalDate monday = today.plusDays(10).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
    private final LocalDate thursday = monday.plusDays(3);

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

    private static String serviceToken() {
        return TestJwtSupport.token(UUID.randomUUID(), "SERVICE");
    }

    private static String guestToken() {
        return TestJwtSupport.token(UUID.randomUUID(), "GUEST");
    }

    /**
     * Loại phòng mới có rate plan mặc định giá gốc 1.000.000, như khi nhận sự kiện
     * RoomTypeCreated.
     */
    private UUID roomTypeOwnedBy(UUID host) {
        UUID roomType = UUID.randomUUID();
        initializePricing.handle(UUID.randomUUID(), roomType, UUID.randomUUID(), host, 1_000_000L, "VND");
        return roomType;
    }

    private String defaultPlanId(UUID host, UUID roomType) throws Exception {
        HttpResponse<String> plans = call("GET", HOST_API + "/room-types/" + roomType + "/rate-plans", hostToken(host),
                null);
        return extract(plans.body(), "id");
    }

    private String quoteBody(UUID roomType, LocalDate in, LocalDate out, Integer rooms) {
        return "{\"roomTypeId\":\"" + roomType + "\",\"checkIn\":\"" + in + "\",\"checkOut\":\"" + out + "\""
                + (rooms == null ? "" : ",\"rooms\":" + rooms) + "}";
    }

    private HttpResponse<String> quote(UUID roomType, LocalDate in, LocalDate out) throws Exception {
        return call("POST", QUOTES, guestToken(), quoteBody(roomType, in, out, null));
    }

    // ----------------------------------------------------------------- báo giá cơ
    // bản

    @Test
    void quotesAThreeNightStayWithFeeTaxAndAnId() throws Exception {
        UUID roomType = roomTypeOwnedBy(UUID.randomUUID());

        HttpResponse<String> response = quote(roomType, monday, monday.plusDays(3));

        assertThat(response.statusCode()).isEqualTo(201);
        String body = response.body();
        assertThat(extract(body, "quoteId")).isNotBlank();
        assertThat(body).contains("\"nights\":3").contains("\"currency\":\"VND\"");
        assertThat(body).contains("\"subtotalMinor\":3000000").contains("\"serviceFeeMinor\":150000")
                .contains("\"taxMinor\":300000").contains("\"totalMinor\":3450000");
        assertThat(body).contains("\"expiresAt\"").contains("\"refundable\":true");
    }

    @Test
    void roomsMultiplyTheTotal() throws Exception {
        UUID roomType = roomTypeOwnedBy(UUID.randomUUID());

        HttpResponse<String> response = call("POST", QUOTES, guestToken(),
                quoteBody(roomType, monday, monday.plusDays(3), 2));

        assertThat(response.body()).contains("\"rooms\":2").contains("\"subtotalMinor\":6000000")
                .contains("\"totalMinor\":6900000");
    }

    @Test
    void sameRequestGivesTheSameAmountsButADifferentQuoteId() throws Exception {
        UUID roomType = roomTypeOwnedBy(UUID.randomUUID());

        HttpResponse<String> first = quote(roomType, monday, monday.plusDays(3));
        HttpResponse<String> second = quote(roomType, monday, monday.plusDays(3));

        assertThat(extract(second.body(), "quoteId")).isNotEqualTo(extract(first.body(), "quoteId"));
        assertThat(second.body()).contains("\"totalMinor\":3450000");
        assertThat(first.body()).contains("\"totalMinor\":3450000");
    }

    // ----------------------------------------------------------------- giá và quy
    // tắc do host đặt

    @Test
    void aDailyRateSetByTheHostChangesThatNightsPrice() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);
        String plan = defaultPlanId(host, roomType);
        String body = "{\"from\":\"" + monday.plusDays(1) + "\",\"to\":\"" + monday.plusDays(2)
                + "\",\"amountMinor\":1500000}";
        assertThat(call("PUT", HOST_API + "/rate-plans/" + plan + "/daily-rates", hostToken(host), body).statusCode())
                .isEqualTo(200);

        HttpResponse<String> response = quote(roomType, monday, monday.plusDays(3));

        assertThat(response.body()).contains("\"subtotalMinor\":3500000");
        assertThat(response.body()).contains("\"amountMinor\":1500000");
    }

    @Test
    void seasonAndWeekendRulesStackInPriorityOrderThroughTheWholeSystem() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);
        String plan = defaultPlanId(host, roomType);
        // Mùa +50% cho thứ Năm và thứ Sáu (ưu tiên 10), cuối tuần +20% (ưu tiên 20)
        String season = "{\"type\":\"SEASON\",\"priority\":10,\"percentBasisPoints\":5000,\"validFrom\":\"" + thursday
                + "\",\"validTo\":\"" + thursday.plusDays(1) + "\"}";
        String weekend = "{\"type\":\"WEEKEND\",\"priority\":20,\"percentBasisPoints\":2000}";
        assertThat(call("POST", HOST_API + "/rate-plans/" + plan + "/rules", hostToken(host), season).statusCode())
                .isEqualTo(201);
        assertThat(call("POST", HOST_API + "/rate-plans/" + plan + "/rules", hostToken(host), weekend).statusCode())
                .isEqualTo(201);

        HttpResponse<String> response = quote(roomType, thursday, thursday.plusDays(3)); // thứ Năm, thứ Sáu, thứ Bảy

        // Thứ Năm: 1.500.000. Thứ Sáu: 1.500.000 x 1,2 = 1.800.000. Thứ Bảy: 1.200.000.
        // Tổng 4.500.000
        assertThat(response.body()).contains("\"subtotalMinor\":4500000").contains("\"serviceFeeMinor\":225000")
                .contains("\"taxMinor\":450000").contains("\"totalMinor\":5175000");
        assertThat(response.body()).contains("\"amountMinor\":1500000").contains("\"amountMinor\":1800000")
                .contains("\"amountMinor\":1200000");
        assertThat(response.body()).contains("\"type\":\"SEASON\"").contains("\"type\":\"WEEKEND\"");
    }

    @Test
    void aLongStayDiscountAppliesOnlyOnceTheStayIsLongEnough() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);
        String plan = defaultPlanId(host, roomType);
        String rule = "{\"type\":\"LONG_STAY\",\"priority\":30,\"percentBasisPoints\":1000,\"minNights\":7}";
        call("POST", HOST_API + "/rate-plans/" + plan + "/rules", hostToken(host), rule);

        HttpResponse<String> sixNights = quote(roomType, monday, monday.plusDays(6));
        HttpResponse<String> sevenNights = quote(roomType, monday, monday.plusDays(7));

        assertThat(sixNights.body()).contains("\"subtotalMinor\":6000000");
        assertThat(sevenNights.body()).as("7 đêm x 900.000").contains("\"subtotalMinor\":6300000");
    }

    @Test
    void aNonRefundablePlanChosenByIdShowsNoRefund() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);
        String create = "{\"name\":\"Khong hoan tien\",\"baseAmountMinor\":800000,\"cancellationPolicy\":\"NON_REFUNDABLE\"}";
        HttpResponse<String> created = call("POST", HOST_API + "/room-types/" + roomType + "/rate-plans",
                hostToken(host), create);
        assertThat(created.statusCode()).isEqualTo(201);
        String planId = extract(created.body(), "id");

        String body = "{\"roomTypeId\":\"" + roomType + "\",\"ratePlanId\":\"" + planId + "\",\"checkIn\":\"" + monday
                + "\",\"checkOut\":\"" + monday.plusDays(2) + "\"}";
        HttpResponse<String> response = call("POST", QUOTES, guestToken(), body);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).contains("\"refundable\":false").contains("\"subtotalMinor\":1600000")
                .contains("\"ratePlanName\":\"Khong hoan tien\"");
    }

    // ----------------------------------------------------------------- chốt giá

    @Test
    void aStoredQuoteDoesNotChangeEvenWhenThePriceChangesAfterwards() throws Exception {
        UUID host = UUID.randomUUID();
        UUID roomType = roomTypeOwnedBy(host);
        String plan = defaultPlanId(host, roomType);
        String quoteId = extract(quote(roomType, monday, monday.plusDays(3)).body(), "quoteId");

        String raise = "{\"name\":\"Standard\",\"baseAmountMinor\":2000000,\"cancellationPolicy\":\"FLEXIBLE\"}";
        assertThat(call("PUT", HOST_API + "/rate-plans/" + plan, hostToken(host), raise).statusCode()).isEqualTo(200);

        HttpResponse<String> stored = call("GET", QUOTES + "/" + quoteId, serviceToken(), null);
        HttpResponse<String> fresh = quote(roomType, monday, monday.plusDays(3));

        assertThat(stored.statusCode()).isEqualTo(200);
        assertThat(stored.body()).as("báo giá cũ vẫn giữ giá cũ").contains("\"totalMinor\":3450000");
        assertThat(fresh.body()).as("báo giá mới theo giá mới").contains("\"totalMinor\":6900000");
    }

    @Test
    void onlyServiceOrAdminMayReadAQuote() throws Exception {
        UUID roomType = roomTypeOwnedBy(UUID.randomUUID());
        String quoteId = extract(quote(roomType, monday, monday.plusDays(2)).body(), "quoteId");
        String path = QUOTES + "/" + quoteId;

        assertThat(call("GET", path, null, null).statusCode()).isEqualTo(401);
        assertThat(call("GET", path, guestToken(), null).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, hostToken(UUID.randomUUID()), null).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, serviceToken(), null).statusCode()).isEqualTo(200);
        assertThat(call("GET", path, TestJwtSupport.token(UUID.randomUUID(), "ADMIN"), null).statusCode())
                .isEqualTo(200);
    }

    @Test
    void anyLoggedInUserMayAskForAQuoteButAnAnonymousCallerMayNot() throws Exception {
        UUID roomType = roomTypeOwnedBy(UUID.randomUUID());
        String body = quoteBody(roomType, monday, monday.plusDays(2), null);

        assertThat(call("POST", QUOTES, null, body).statusCode()).isEqualTo(401);
        assertThat(call("POST", QUOTES, guestToken(), body).statusCode()).isEqualTo(201);
        assertThat(call("POST", QUOTES, hostToken(UUID.randomUUID()), body).statusCode()).isEqualTo(201);
    }

    @Test
    void anUnknownQuoteReturns404() throws Exception {
        HttpResponse<String> response = call("GET", QUOTES + "/" + UUID.randomUUID(), serviceToken(), null);

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("QUOTE_NOT_FOUND");
    }

    // ----------------------------------------------------------------- dữ liệu sai

    @Test
    void invalidRequestsReturn400() throws Exception {
        UUID roomType = roomTypeOwnedBy(UUID.randomUUID());
        LocalDate yesterday = today.minusDays(1);

        HttpResponse<String> missingRoomType = call("POST", QUOTES, guestToken(),
                "{\"checkIn\":\"" + monday + "\",\"checkOut\":\"" + monday.plusDays(2) + "\"}");
        HttpResponse<String> reversed = quote(roomType, monday.plusDays(2), monday);
        HttpResponse<String> past = quote(roomType, yesterday, yesterday.plusDays(2));
        HttpResponse<String> tooLong = quote(roomType, monday, monday.plusDays(31));
        HttpResponse<String> zeroRooms = call("POST", QUOTES, guestToken(),
                quoteBody(roomType, monday, monday.plusDays(2), 0));

        assertThat(missingRoomType.statusCode()).isEqualTo(400);
        assertThat(missingRoomType.body()).contains("VALIDATION_ERROR");
        assertThat(reversed.statusCode()).isEqualTo(400);
        assertThat(reversed.body()).contains("INVALID_RANGE");
        assertThat(past.statusCode()).isEqualTo(400);
        assertThat(tooLong.statusCode()).isEqualTo(400);
        assertThat(zeroRooms.statusCode()).isEqualTo(400);
    }

    @Test
    void anUnknownRoomTypeReturns404() throws Exception {
        HttpResponse<String> response = quote(UUID.randomUUID(), monday, monday.plusDays(2));

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(response.body()).contains("ROOM_TYPE_NOT_FOUND");
    }
}
