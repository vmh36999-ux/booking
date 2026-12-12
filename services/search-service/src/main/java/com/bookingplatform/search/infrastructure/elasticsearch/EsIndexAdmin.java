package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.application.coordination.SearchMutationLock;
import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.domain.exception.IndexUnavailableException;
import com.bookingplatform.search.domain.exception.ReindexInProgressException;
import com.bookingplatform.search.domain.model.IndexInfo;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.PriceSignalEntry;
import com.bookingplatform.search.domain.model.ReindexResult;
import com.bookingplatform.search.domain.port.IndexAdmin;
import com.bookingplatform.search.domain.port.SignalStore;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

@Component
public class EsIndexAdmin implements IndexAdmin {

        private static final Logger log = LoggerFactory.getLogger(EsIndexAdmin.class);

        private static final Pattern VERSIONED = Pattern.compile("^(.*)_v(\\d+)$");

        /**
         * Chỉ áp dụng giá nếu version mới hơn giá đang có trên document.
         * Tránh giá cũ ghi đè giá mới trong quá trình reconcile.
         */
        private static final String PRICE_SCRIPT = "if (!ctx._source.containsKey('price_version') "
                        + "|| ctx._source.price_version == null "
                        + "|| ctx._source.price_version < params.version) { "
                        + "ctx._source.price_from = params.price; "
                        + "ctx._source.currency = params.currency; "
                        + "ctx._source.price_version = params.version; "
                        + "} else { ctx.op = 'none'; }";

        private final EsHttp http;
        private final EsIndexBootstrap bootstrap;
        private final EsWriteTargets targets;
        private final SearchProperties properties;
        private final SignalStore signals;
        private final SearchMutationLock mutationLock;

        /**
         * Chỉ cho phép một lần reindex chạy tại một thời điểm.
         */
        private final AtomicBoolean reindexing = new AtomicBoolean(false);

        public EsIndexAdmin(
                        EsHttp http,
                        EsIndexBootstrap bootstrap,
                        EsWriteTargets targets,
                        SearchProperties properties,
                        SignalStore signals,
                        SearchMutationLock mutationLock) {
                this.http = http;
                this.bootstrap = bootstrap;
                this.targets = targets;
                this.properties = properties;
                this.signals = signals;
                this.mutationLock = mutationLock;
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
                        EsHttp.Response response = http.require(
                                        http.send(
                                                        HttpMethod.GET,
                                                        "/" + properties.readAlias() + "/_count"),
                                        "counting documents");

                        count = ((Number) http.json(response).get("count"))
                                        .longValue();
                }

                return new IndexInfo(
                                properties.readAlias(),
                                read,
                                properties.writeAlias(),
                                write,
                                count);
        }

        @Override
        public void refresh() {
                http.require(
                                http.send(
                                                HttpMethod.POST,
                                                "/" + properties.readAlias() + "/_refresh"),
                                "refreshing index");
        }

        /**
         * Reindex và tạm dừng toàn bộ writer.
         *
         * Writer thông thường sử dụng read lock.
         * Reindex sử dụng write lock để:
         * - Chờ toàn bộ writer đang chạy hoàn tất.
         * - Chặn writer mới trong suốt quá trình reindex.
         */
        @Override
        public ReindexResult reindex() {
                if (!reindexing.compareAndSet(false, true)) {
                        throw new ReindexInProgressException();
                }

                try (SearchMutationLock.Guard ignored = mutationLock.forReindex()) {
                        return reindexWhileWritersPaused();
                } finally {
                        reindexing.set(false);
                }
        }

        /**
         * Toàn bộ phương thức chạy khi exclusive lock đang được giữ.
         */
        private ReindexResult reindexWhileWritersPaused() {
                long started = System.nanoTime();

                bootstrap.ensure();

                // 1. Xác định index hiện tại.
                List<String> readIndices = bootstrap.indicesOf(properties.readAlias());

                if (readIndices.size() != 1) {
                        throw new IndexUnavailableException(
                                        "Alias " + properties.readAlias()
                                                        + " must point to exactly one index, currently: "
                                                        + readIndices);
                }

                String current = readIndices.get(0);
                String next = nextName(current);

                // Write alias ban đầu phải trỏ vào đúng index hiện tại.
                List<String> writeIndices = bootstrap.indicesOf(properties.writeAlias());

                if (writeIndices.size() != 1 || !writeIndices.contains(current)) {
                        throw new IndexUnavailableException(
                                        "Write alias " + properties.writeAlias()
                                                        + " must point only to " + current
                                                        + ", currently: " + writeIndices);
                }

                // 2. Tạo index mới.
                EsHttp.Response created = http.send(
                                HttpMethod.PUT,
                                "/" + next,
                                bootstrap.mappingJson());

                if (created.status() == 400
                                && created.body().contains("resource_already_exists_exception")) {
                        throw new ReindexInProgressException(next);
                }

                http.require(created, "creating index " + next);

                long copied;
                boolean switched = false;

                try {
                        /*
                         * 3. Bật dual-write.
                         *
                         * Toàn bộ writer đang bị khóa nên không có thao tác ghi
                         * nào sử dụng write-target cache cũ.
                         */
                        alias("add", next, properties.writeAlias());

                        targets.invalidate();

                        refreshIndex(current);

                        /*
                         * 4. Copy dữ liệu.
                         *
                         * Writer tiếp tục bị chặn trong toàn bộ quá trình copy.
                         */
                        copied = copy(current, next);

                        /*
                         * 5. Reconcile giá mới nhất.
                         *
                         * UpdatePrice cũng đang bị khóa nên SignalStore
                         * không thể thay đổi trong lúc lấy snapshot.
                         */
                        reconcilePrices(next);

                        // 6. Refresh index mới.
                        refreshIndex(next);

                        // 7. Chuyển read alias nguyên tử.
                        switchReadAlias(current, next);
                        switched = true;

                } catch (RuntimeException e) {

                        /*
                         * Nếu request switch alias thành công ở Elasticsearch
                         * nhưng response bị mất, kiểm tra trạng thái thực tế
                         * trước khi cleanup.
                         */
                        if (!switched && readAliasMayPointTo(next)) {
                                switched = true;
                        }

                        if (!switched) {
                                cleanup(next);
                        } else {
                                log.error(
                                                "Read alias may already point to {}; "
                                                                + "keeping the new index for safety",
                                                next,
                                                e);
                        }

                        throw e;
                }

                /*
                 * 8. Gỡ index cũ khỏi write alias.
                 * Sau đó invalidate cache để writer lấy target mới
                 * khi reindex nhả lock.
                 */
                try {
                        alias("remove", current, properties.writeAlias());

                        targets.invalidate();

                        // 9. Xóa index cũ.
                        http.require(
                                        http.send(
                                                        HttpMethod.DELETE,
                                                        "/" + current),
                                        "deleting old index " + current);

                } catch (RuntimeException e) {
                        log.warn(
                                        "Reindex completed, but cleanup of old index {} failed: {}",
                                        current,
                                        e.getMessage());
                }

                return new ReindexResult(
                                current,
                                next,
                                copied,
                                (System.nanoTime() - started) / 1_000_000);
        }

        /**
         * Đọc giá mới nhất từ SignalStore bằng một PIT snapshot,
         * sau đó áp giá trực tiếp lên index đích.
         *
         * Không ghi qua write alias vì chỉ cần reconcile
         * index mới trước khi chuyển read alias.
         */
        private void reconcilePrices(String target) {
                List<PriceSignalEntry> entries = signals.findAllPrices();

                int applied = 0;
                int skipped = 0;

                for (PriceSignalEntry entry : entries) {
                        PriceSignal price = entry.price();

                        boolean found = applyPrice(
                                        target,
                                        entry.propertyId().toString(),
                                        price);

                        if (found) {
                                applied++;
                        } else {
                                // Giá có thể tồn tại trước khi khách sạn được đăng
                                // hoặc property đã bị xóa khỏi index.
                                skipped++;
                        }
                }

                log.info(
                                "Price reconciliation completed for {}: "
                                                + "total={}, applied={}, skipped={}",
                                target,
                                entries.size(),
                                applied,
                                skipped);
        }

        /**
         * Cập nhật giá trên một index cụ thể.
         *
         * @return true nếu document tồn tại và update được xử lý.
         */
        private boolean applyPrice(
                        String target,
                        String propertyId,
                        PriceSignal price) {

                Map<String, Object> params = Map.of(
                                "price", price.priceFromMinor(),
                                "currency", price.currency(),
                                "version", price.version());

                Map<String, Object> body = Map.of(
                                "script",
                                Map.of(
                                                "lang", "painless",
                                                "source", PRICE_SCRIPT,
                                                "params", params));

                EsHttp.Response response = http.send(
                                HttpMethod.POST,
                                "/" + target + "/_update/" + propertyId,
                                body);

                if (response.status() == 404) {
                        return false;
                }

                http.require(
                                response,
                                "reconciling price for property " + propertyId);

                return true;
        }

        /**
         * Refresh index đích sau khi reconcile.
         */
        private void refreshIndex(String index) {
                http.require(
                                http.send(
                                                HttpMethod.POST,
                                                "/" + index + "/_refresh"),
                                "refreshing reindexed index " + index);
        }

        /**
         * Chuyển read alias.
         */
        private void switchReadAlias(String current, String next) {
                http.require(
                                http.send(
                                                HttpMethod.POST,
                                                "/_aliases",
                                                Map.of(
                                                                "actions",
                                                                List.of(
                                                                                Map.of(
                                                                                                "remove",
                                                                                                Map.of(
                                                                                                                "index",
                                                                                                                current,
                                                                                                                "alias",
                                                                                                                properties.readAlias())),
                                                                                Map.of(
                                                                                                "add",
                                                                                                Map.of(
                                                                                                                "index",
                                                                                                                next,
                                                                                                                "alias",
                                                                                                                properties.readAlias()))))),
                                "switching read alias");
        }

        /**
         * Kiểm tra read alias sau lỗi không xác định được kết quả switch.
         *
         * Nếu không thể xác minh vì Elasticsearch đang lỗi,
         * trả true để tránh xóa nhầm index mới.
         */
        private boolean readAliasMayPointTo(String index) {
                try {
                        return bootstrap.indicesOf(properties.readAlias())
                                        .contains(index);
                } catch (RuntimeException e) {
                        log.warn(
                                        "Could not verify read alias after reindex failure: {}",
                                        e.getMessage());

                        return true;
                }
        }

        /**
         * Copy toàn bộ document.
         *
         * External versioning giúp bản cũ không ghi đè bản mới hơn.
         */
        @SuppressWarnings("unchecked")
        private long copy(String from, String to) {
                Map<String, Object> body = Map.of(
                                "conflicts", "proceed",
                                "source", Map.of(
                                                "index", from,
                                                "size", 1000),
                                "dest", Map.of(
                                                "index", to,
                                                "version_type", "external"));

                EsHttp.Response response = http.require(
                                http.send(
                                                HttpMethod.POST,
                                                "/_reindex?wait_for_completion=true&refresh=true",
                                                body),
                                "copying data to " + to);

                Map<String, Object> result = http.json(response);

                Object failures = result.get("failures");

                if (failures instanceof List<?> list && !list.isEmpty()) {
                        throw new IndexUnavailableException(
                                        "Reindex failed with errors: " + list);
                }

                return ((Number) result.getOrDefault("created", 0))
                                .longValue()
                                + ((Number) result.getOrDefault("updated", 0))
                                                .longValue();
        }

        private void alias(
                        String action,
                        String index,
                        String alias) {

                http.require(
                                http.send(
                                                HttpMethod.POST,
                                                "/_aliases",
                                                Map.of(
                                                                "actions",
                                                                List.of(
                                                                                Map.of(
                                                                                                action,
                                                                                                Map.of(
                                                                                                                "index",
                                                                                                                index,
                                                                                                                "alias",
                                                                                                                alias))))),
                                action + " alias " + alias);
        }

        /**
         * Cleanup index mới nếu reindex thất bại
         * trước khi read alias chuyển.
         */
        private void cleanup(String next) {
                try {
                        alias("remove", next, properties.writeAlias());
                } catch (RuntimeException ignored) {
                        // Có thể write alias chưa được gắn.
                }

                targets.invalidate();

                try {
                        http.send(
                                        HttpMethod.DELETE,
                                        "/" + next);
                } catch (RuntimeException e) {
                        log.warn(
                                        "Failed to delete incomplete index {}: {}",
                                        next,
                                        e.getMessage());
                }
        }

        /**
         * properties_v1 -> properties_v2.
         */
        public static String nextName(String current) {
                Matcher matcher = VERSIONED.matcher(current);

                return matcher.matches()
                                ? matcher.group(1) + "_v"
                                                + (Long.parseLong(matcher.group(2)) + 1)
                                : current + "_v2";
        }
}