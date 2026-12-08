package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.config.SearchProperties;
import com.bookingplatform.search.domain.exception.IndexUnavailableException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

/**
 * Tạo index đầu tiên (properties_v1) cùng hai alias (đọc, ghi) và index "tín
 * hiệu", nếu chưa có.
 * Gọi nhiều lần, từ nhiều bản service cùng lúc, đều an toàn.
 */
@Component
public class EsIndexBootstrap {
    private final EsHttp http;
    private final SearchProperties properties;

    public EsIndexBootstrap(EsHttp http, SearchProperties properties) {
        this.http = http;
        this.properties = properties;
    }

    public void ensure() {
        // Kiểm tra alias đọc đang trỏ đến index nào.
        List<String> readIndices = indicesOf(properties.readAlias());
        String index;
        if (readIndices.isEmpty()) {
            index = properties.readAlias() + "_v1";
            EsHttp.Response created = http.send(HttpMethod.PUT, "/" + index, mappingJson());
            if (!created.ok() && !isAlreadyExists(created)) {
                http.require(created, "create index" + index);
            }
            http.require(http.send(HttpMethod.POST, "/_aliases",
                    Map.of("actions", List.of(Map.of("add", Map.of("index", index, "alias", properties.readAlias()))))),
                    "attaching read alias");
        } else {
            index = readIndices.get(0);
        }
        if (indicesOf(properties.writeAlias()).isEmpty()) {
            http.require(http.send(HttpMethod.POST, "/_aliases",
                    Map.of("actions", List.of(Map.of("add", Map.of(
                            "index", index,
                            "alias", properties.writeAlias()))))),
                    "attaching write alias");
        }
        EsHttp.Response signals = http.send(HttpMethod.PUT, "/" + properties.signalsIndex(),
                resource("elasticsearch/signals-index.json"));
        if (!signals.ok() && !isAlreadyExists(signals)) {
            http.require(signals, "Create signal index");
        }
    }

    /** Các index mà một alias đang trỏ vào (rỗng nếu alias chưa có). */
    public List<String> indicesOf(String alias) {
        EsHttp.Response response = http.send(HttpMethod.GET, "/_alias/" + alias);
        if (response.status() == 404) {
            return List.of();
        }
        http.require(response, "read alias" + alias);
        return List.copyOf(http.json(response).keySet());
    }

    public String mappingJson() {
        return resource("elasticsearch/properties-index.json");
    }

    private static boolean isAlreadyExists(EsHttp.Response response) {
        return response.status() == 400 && response.body().contains("resource_already_exists_exception");
    }

    private static String resource(String path) {
        try {
            return new String(new ClassPathResource(path).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new IndexUnavailableException("unreadable " + path + ": " + e.getMessage());
        }
    }
}
