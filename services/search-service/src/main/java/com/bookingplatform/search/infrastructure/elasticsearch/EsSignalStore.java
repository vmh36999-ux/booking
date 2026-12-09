package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.domain.exception.IndexUnavailableException;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.PriceSignalEntry;
import com.bookingplatform.search.domain.port.SignalStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

@Component
public class EsSignalStore implements SignalStore {

    private static final int PAGE_SIZE = 500;
    private static final String PIT_KEEP_ALIVE = "2m";

    private final EsHttp http;
    private final EsIndexBootstrap bootstrap;
    private final SearchProperties properties;

    public EsSignalStore(
            EsHttp http,
            EsIndexBootstrap bootstrap,
            SearchProperties properties) {
        this.http = http;
        this.bootstrap = bootstrap;
        this.properties = properties;
    }

    @Override
    public Optional<PriceSignal> findPrice(UUID propertyId) {
        EsHttp.Response response = http.send(
                HttpMethod.GET,
                "/" + properties.signalsIndex() + "/_doc/" + propertyId);

        if (response.status() == 404) {
            return Optional.empty();
        }

        http.require(response, "reading pricing for property " + propertyId);

        Map<String, Object> json = http.json(response);

        if (!(json.get("_source") instanceof Map<?, ?> source)
                || source.get("price_from") == null) {
            return Optional.empty();
        }

        return Optional.of(toPriceSignal(source));
    }

    @Override
    public boolean savePrice(UUID propertyId, PriceSignal price) {
        Map<String, Object> source = Map.of(
                "price_from", price.priceFromMinor(),
                "currency", price.currency(),
                "price_version", price.version());

        String uri = "/" + properties.signalsIndex()
                + "/_doc/" + propertyId
                + "?version=" + price.version()
                + "&version_type=external";

        EsHttp.Response response = http.send(HttpMethod.PUT, uri, source);

        if (response.status() == 404
                || (response.status() == 400
                        && response.body().contains("index_not_found"))) {
            bootstrap.ensure();
            response = http.send(HttpMethod.PUT, uri, source);
        }

        if (response.status() == 409) {
            return false;
        }

        http.require(response, "saving pricing for property " + propertyId);
        return true;
    }

    @Override
    public List<PriceSignalEntry> findAllPrices() {
        bootstrap.ensure();

        String pitId = openPit();
        List<PriceSignalEntry> results = new ArrayList<>();
        List<Object> searchAfter = null;

        try {
            while (true) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("size", PAGE_SIZE);
                body.put("track_total_hits", false);
                body.put("pit", Map.of(
                        "id", pitId,
                        "keep_alive", PIT_KEEP_ALIVE));
                body.put("sort", List.of(
                        Map.of("_shard_doc", "asc")));
                body.put("query", Map.of("match_all", Map.of()));

                if (searchAfter != null) {
                    body.put("search_after", searchAfter);
                }

                EsHttp.Response response = http.require(
                        http.send(HttpMethod.POST, "/_search", body),
                        "reading price signals from PIT");

                Map<String, Object> json = http.json(response);

                if (json.get("pit_id") instanceof String updated
                        && !updated.isBlank()) {
                    pitId = updated;
                }

                Object hitsObject = json.get("hits");

                if (!(hitsObject instanceof Map<?, ?> hits)
                        || !(hits.get("hits") instanceof List<?> items)
                        || items.isEmpty()) {
                    break;
                }

                for (Object item : items) {
                    if (!(item instanceof Map<?, ?> hit)
                            || !(hit.get("_source") instanceof Map<?, ?> source)
                            || hit.get("_id") == null
                            || source.get("price_from") == null
                            || source.get("price_version") == null) {
                        continue;
                    }

                    UUID propertyId = UUID.fromString(
                            String.valueOf(hit.get("_id")));

                    results.add(new PriceSignalEntry(
                            propertyId,
                            toPriceSignal(source)));
                }

                Object lastItem = items.get(items.size() - 1);

                if (!(lastItem instanceof Map<?, ?> lastHit)
                        || !(lastHit.get("sort") instanceof List<?> values)
                        || values.isEmpty()) {
                    throw new IndexUnavailableException(
                            "PIT response is missing search_after values");
                }

                searchAfter = new ArrayList<>(values);

                if (items.size() < PAGE_SIZE) {
                    break;
                }
            }

            return List.copyOf(results);
        } finally {
            closePit(pitId);
        }
    }

    private String openPit() {
        EsHttp.Response response = http.require(
                http.send(
                        HttpMethod.POST,
                        "/" + properties.signalsIndex()
                                + "/_pit?keep_alive=" + PIT_KEEP_ALIVE),
                "opening price signals PIT");

        Object id = http.json(response).get("id");

        if (!(id instanceof String value) || value.isBlank()) {
            throw new IndexUnavailableException(
                    "Elasticsearch did not return a PIT ID");
        }

        return value;
    }

    private void closePit(String pitId) {
        try {
            http.send(
                    HttpMethod.DELETE,
                    "/_pit",
                    Map.of("id", pitId));
        } catch (RuntimeException ignored) {
            // PIT tự hết hạn nếu không đóng được.
        }
    }

    private static PriceSignal toPriceSignal(Map<?, ?> source) {
        return new PriceSignal(
                ((Number) source.get("price_from")).longValue(),
                (String) source.get("currency"),
                ((Number) source.get("price_version")).longValue());
    }
}