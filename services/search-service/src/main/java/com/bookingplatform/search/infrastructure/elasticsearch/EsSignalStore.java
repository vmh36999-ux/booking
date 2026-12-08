package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.port.SignalStore;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/**
 * Giữ giá của khách sạn trong index nhỏ "property_signals" (id là propertyId),
 * cũng theo số phiên bản bên ngoài.
 */
@Component
public class EsSignalStore implements SignalStore {
    private final EsHttp http;
    private final EsIndexBootstrap bootstrap;
    private final SearchProperties properties;

    public EsSignalStore(EsHttp http, EsIndexBootstrap bootstrap, SearchProperties properties) {
        this.http = http;
        this.bootstrap = bootstrap;
        this.properties = properties;
    }

    @Override
    public Optional<PriceSignal> findPrice(UUID propertyId) {
        EsHttp.Response response = http.send(HttpMethod.GET, "/" + properties.signalsIndex() + "/_doc/" + propertyId);
        if (response.status() == 404) {
            return Optional.empty();
        }
        http.require(response, "reading pricing for property " + propertyId);
        Map<String, Object> json = http.json(response);
        if (!(json.get("_source") instanceof Map<?, ?> source) || source.get("price_from") == null) {
            return Optional.empty();
        }
        return Optional.of(new PriceSignal(
                ((Number) source.get("price_from")).longValue(),
                (String) source.get("currency"),
                ((Number) source.get("price_version")).longValue()));
    }

    @Override
    public boolean savePrice(UUID propertyId, PriceSignal price) {
        Map<String, Object> source = Map.of("price_from", price.priceFromMinor(), "currency", price.currency(),
                "price_version", price.version());
        String uri = "/" + properties.signalsIndex() + "/_doc/" + propertyId + "?version=" + price.version()
                + "&version_type=external";
        EsHttp.Response response = http.send(HttpMethod.PUT, uri, source);
        if (response.status() == 404 || (response.status() == 400 && response.body().contains("index_not_found"))) {
            bootstrap.ensure(); // index tín hiệu chưa có: tạo rồi ghi lại
            response = http.send(HttpMethod.PUT, uri, source);
        }
        if (response.status() == 409) {
            return false; // giá cũ hơn hoặc trùng
        }
        http.require(response, "saving pricing for property " + propertyId);
        return true;
    }
}
