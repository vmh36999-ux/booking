package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.domain.model.IndexedProperty;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.SearchPage;
import com.bookingplatform.search.domain.port.PropertyIndex;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

@Component
public class EsPropertyIndex implements PropertyIndex {
    /**
     * Chỉ cập nhật giá nếu giá mới có phiên bản lớn hơn giá đang có trên tài liệu.
     * Nếu không thì "none" (không làm gì).
     */
    private static final String PRICE_SCRIPT = "if (ctx._source.price_version != null && ctx._source.price_version >= params.version) "
            + "{ ctx.op = 'none' } "
            + "else { ctx._source.price_from = params.price; ctx._source.currency = params.currency; ctx._source.price_version = params.version; }";
    private final EsHttp http;
    private final EsWriteTargets targets;
    private final SearchProperties properties;

    public EsPropertyIndex(EsHttp http, EsWriteTargets targets, SearchProperties properties) {
        this.http = http;
        this.targets = targets;
        this.properties = properties;
    }

    /**
     * PUT .../_doc/{id}?version=N&version_type=external: Elasticsearch chỉ nhận nếu
     * N lớn hơn phiên bản đang có.
     * Lỗi 409 (conflict) nghĩa là sự kiện này cũ hơn hoặc trùng với bản đang có: bỏ
     * qua, KHÔNG phải lỗi.
     */
    @Override
    public void upsert(UUID propertyId, Map<String, Object> source, long version) {
        writeToTargets(index -> {
            EsHttp.Response response = http.send(
                    HttpMethod.PUT,
                    "/" + index + "/_doc/" + propertyId
                            + "?version=" + version
                            + "&version_type=external",
                    source);

            if (response.status() != 409) {
                http.require(response, "upserting property " + propertyId);
            }
        });
    }

    @Override
    public void delete(UUID propertyId, long version) {
        writeToTargets(index -> {
            EsHttp.Response response = http.send(
                    HttpMethod.DELETE,
                    "/" + index + "/_doc/" + propertyId
                            + "?version=" + version
                            + "&version_type=external");

            if (response.status() != 404 && response.status() != 409) {
                http.require(response, "deleting property " + propertyId);
            }
        });
    }

    @Override
    public boolean applyPrice(UUID propertyId, PriceSignal price) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("price", price.priceFromMinor());
        params.put("currency", price.currency());
        params.put("version", price.version());

        Map<String, Object> body = Map.of(
                "script",
                Map.of(
                        "lang", "painless",
                        "source", PRICE_SCRIPT,
                        "params", params));

        // Lượt 1: targets đang cache.
        boolean found = applyPriceTo(propertyId, body);

        // Lượt 2: refresh targets để bắt kịp thay đổi alias.
        targets.invalidate();
        found |= applyPriceTo(propertyId, body);

        return found;
    }

    private void writeToTargets(TargetWriter writer) {
        // Lượt 1.
        for (String index : targets.current()) {
            writer.write(index);
        }

        // Lượt 2: ghi bù vào targets mới nhất.
        targets.invalidate();

        for (String index : targets.current()) {
            writer.write(index);
        }
    }

    private boolean applyPriceTo(
            UUID propertyId,
            Map<String, Object> body) {
        boolean found = false;

        for (String index : targets.current()) {
            EsHttp.Response response = http.send(
                    HttpMethod.POST,
                    "/" + index + "/_update/" + propertyId,
                    body);

            if (response.status() == 404) {
                continue;
            }

            http.require(response, "updating price for property " + propertyId);
            found = true;
        }

        return found;
    }

    @FunctionalInterface
    private interface TargetWriter {
        void write(String index);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> findSource(UUID propertyId) {
        EsHttp.Response response = http.send(HttpMethod.GET, "/" + properties.readAlias() + "/_doc/" + propertyId);
        if (response.status() == 404) {
            return Optional.empty();
        }
        http.require(response, "reading property " + propertyId);
        Object source = http.json(response).get("_source");
        return source instanceof Map<?, ?> map ? Optional.of((Map<String, Object>) map) : Optional.empty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public SearchPage search(String text, String city, int size) {
        List<Object> must = new ArrayList<>();
        if (text != null && !text.isBlank()) {
            must.add(Map.of("multi_match",
                    Map.of("query", text, "fields", List.of("name^3", "city^2", "description", "address"))));
        }
        if (city != null && !city.isBlank()) {
            must.add(Map.of("match", Map.of("city", Map.of("query", city, "operator", "and"))));
        }
        Map<String, Object> query = must.isEmpty() ? Map.of("match_all", Map.of())
                : Map.of("bool", Map.of("must", must));
        Map<String, Object> body = Map.of("size", size, "track_total_hits", true, "query", query);

        EsHttp.Response response = http
                .require(http.send(HttpMethod.POST, "/" + properties.readAlias() + "/_search", body), "tìm kiếm");
        Map<String, Object> hits = (Map<String, Object>) http.json(response).get("hits");
        long total = ((Number) ((Map<String, Object>) hits.get("total")).get("value")).longValue();
        List<IndexedProperty> results = new ArrayList<>();
        for (Object item : (List<Object>) hits.get("hits")) {
            Map<String, Object> hit = (Map<String, Object>) item;
            Map<String, Object> source = (Map<String, Object>) hit.get("_source");
            results.add(new IndexedProperty(
                    String.valueOf(hit.get("_id")),
                    (String) source.get("name"),
                    (String) source.get("city"),
                    (String) source.get("country"),
                    source.get("price_from") instanceof Number n ? n.longValue() : 0L,
                    (String) source.get("currency"),
                    source.get("max_guests") instanceof Number m ? m.intValue() : 0));
        }
        return new SearchPage(total, results);
    }
}
