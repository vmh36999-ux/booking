package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.domain.exception.IndexUnavailableException;
import com.bookingplatform.search.domain.exception.ReindexInProgressException;
import com.bookingplatform.search.domain.model.IndexInfo;
import com.bookingplatform.search.domain.model.ReindexResult;
import com.bookingplatform.search.domain.port.IndexAdmin;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/**
 * Công cụ quản trị index. Quan trọng nhất: reindex KHÔNG DOWNTIME.
 *
 * Các bước (alias "properties" luôn trỏ vào đúng một index, nên truy vấn không
 * bao giờ thấy index trống hay dở dang):
 * 1. Tạo index mới properties_v(N+1) theo mapping hiện tại.
 * 2. Cho alias GHI trỏ vào cả index cũ và mới: từ giờ mọi thay đổi (đăng, sửa,
 * gỡ, đổi giá) được ghi vào CẢ HAI.
 * 3. Chép toàn bộ dữ liệu từ index cũ sang index mới (_reindex). Dùng phiên bản
 * bên ngoài nên không ghi đè bản mới hơn.
 * 4. Đổi alias ĐỌC từ index cũ sang index mới trong MỘT thao tác nguyên tử.
 * 5. Bỏ index cũ khỏi alias GHI, rồi xóa index cũ.
 */
@Component
public class EsIndexAdmin implements IndexAdmin {

    private static final Logger log = LoggerFactory.getLogger(EsIndexAdmin.class);
    private static final Pattern VERSIONED = Pattern.compile("^(.*)_v(\\d+)$");

    private final EsHttp http;
    private final EsIndexBootstrap bootstrap;
    private final EsWriteTargets targets;
    private final SearchProperties properties;

    public EsIndexAdmin(EsHttp http, EsIndexBootstrap bootstrap, EsWriteTargets targets, SearchProperties properties) {
        this.http = http;
        this.bootstrap = bootstrap;
        this.targets = targets;
        this.properties = properties;
    }

    @Override
    public void ensureIndex() {
        bootstrap.ensure();
    }

    @Override
    public IndexInfo info() {
        List<String> read = bootstrap.indicesOf(properties.readAlias());
        List<String> write = bootstrap.indicesOf(properties.writeAlias());
        long count = 0;
        if (!read.isEmpty()) {
            EsHttp.Response response = http.require(http.send(HttpMethod.GET, "/" + properties.readAlias() + "/_count"),
                    "counting documents");
            count = ((Number) http.json(response).get("count")).longValue();
        }
        return new IndexInfo(properties.readAlias(), read, properties.writeAlias(), write, count);
    }

    @Override
    public void refresh() {
        http.require(http.send(HttpMethod.POST, "/" + properties.readAlias() + "/_refresh"), "refreshing index");
    }

    @Override
    public ReindexResult reindex() {
        long started = System.nanoTime();
        bootstrap.ensure();
        List<String> readIndices = bootstrap.indicesOf(properties.readAlias());
        if (readIndices.size() != 1) {
            throw new IndexUnavailableException(
                    "Alias " + properties.readAlias() + " must point to exactly one index, currently: " + readIndices);
        }
        String current = readIndices.get(0);
        String next = nextName(current);

        // Bước 1: tạo index mới. Nếu đã tồn tại thì đang có lần reindex khác: đây cũng
        // là "khóa" chống chạy hai lần cùng lúc.
        EsHttp.Response created = http.send(HttpMethod.PUT, "/" + next, bootstrap.mappingJson());
        if (created.status() == 400 && created.body().contains("resource_already_exists_exception")) {
            throw new ReindexInProgressException(next);
        }
        http.require(created, "creating index " + next);

        long copied;
        try {
            // Bước 2: ghi kép
            alias("add", next, properties.writeAlias());
            targets.invalidate();
            pause(); // chờ mọi bản service nhận ra danh sách ghi mới

            // Bước 3: chép dữ liệu
            copied = copy(current, next);

            // Bước 4: đổi alias đọc, nguyên tử
            http.require(http.send(HttpMethod.POST, "/_aliases", Map.of("actions", List.of(
                    Map.of("remove", Map.of("index", current, "alias", properties.readAlias())),
                    Map.of("add", Map.of("index", next, "alias", properties.readAlias()))))), "switching read alias");
        } catch (RuntimeException e) {
            cleanup(next);
            throw e;
        }

        // Bước 5: dọn index cũ (index mới đã chạy thật, lỗi ở đây chỉ để lại rác chứ
        // không làm hỏng gì)
        try {
            alias("remove", current, properties.writeAlias());
            targets.invalidate();
            pause();
            http.require(http.send(HttpMethod.DELETE, "/" + current), "deleting old index " + current);
        } catch (RuntimeException e) {
            log.warn("Reindex completed, but cleanup of old index {} failed; manual deletion required: {}", current,
                    e.getMessage());
        }
        return new ReindexResult(current, next, copied, (System.nanoTime() - started) / 1_000_000);
    }

    @SuppressWarnings("unchecked")
    private long copy(String from, String to) {
        Map<String, Object> body = Map.of(
                "conflicts", "proceed",
                "source", Map.of("index", from, "size", 1000),
                "dest", Map.of("index", to, "version_type", "external"));
        EsHttp.Response response = http.require(
                http.send(HttpMethod.POST, "/_reindex?wait_for_completion=true&refresh=true", body),
                "copying data to " + to);
        Map<String, Object> result = http.json(response);
        Object failures = result.get("failures");
        if (failures instanceof List<?> list && !list.isEmpty()) {
            throw new IndexUnavailableException("Reindex failed with errors: " + list);
        }
        return ((Number) result.getOrDefault("created", 0)).longValue()
                + ((Number) result.getOrDefault("updated", 0)).longValue();
    }

    private void alias(String action, String index, String alias) {
        http.require(http.send(HttpMethod.POST, "/_aliases",
                Map.of("actions", List.of(Map.of(action, Map.of("index", index, "alias", alias))))),
                action + " alias " + alias);
    }

    /**
     * Hủy lần reindex dở: bỏ index mới khỏi alias ghi và xóa nó. Cố gắng hết sức,
     * không ném lỗi.
     */
    private void cleanup(String next) {
        try {
            alias("remove", next, properties.writeAlias());
        } catch (RuntimeException ignored) {
            // alias có thể chưa được gắn
        }
        targets.invalidate();
        try {
            http.send(HttpMethod.DELETE, "/" + next);
        } catch (RuntimeException e) {
            log.warn("Failed to delete incomplete index {}: {}", next, e.getMessage());
        }
    }

    /**
     * properties_v1 thành properties_v2; tên không theo mẫu thì thêm hậu tố _v2.
     */
    public static String nextName(String current) {
        Matcher m = VERSIONED.matcher(current);
        return m.matches() ? m.group(1) + "_v" + (Long.parseLong(m.group(2)) + 1) : current + "_v2";
    }

    private void pause() {
        try {
            Thread.sleep(properties.writeTargetsTtl().plusMillis(500).toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IndexUnavailableException("Interrupted while reindexing");
        }
    }
}