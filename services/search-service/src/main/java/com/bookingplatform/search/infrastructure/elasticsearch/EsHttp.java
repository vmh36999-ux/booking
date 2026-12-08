package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.domain.exception.IndexUnavailableException;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.ObjectMapper;

/**
 * Lớp mỏng quanh RestClient: gửi một lệnh REST tới Elasticsearch và trả về (mã
 * trạng thái, nội dung).
 * KHÔNG ném lỗi theo mã trạng thái: nơi gọi tự quyết 404 hay 409 có phải lỗi
 * hay không.
 */
@Component
public class EsHttp {

    public record Response(int status, String body) {
        public boolean ok() {
            return status >= 200 && status < 300;
        }
    }

    private final RestClient client;
    private final ObjectMapper objectMapper;

    public EsHttp(RestClient elasticsearchRestClient, ObjectMapper objectMapper) {
        this.client = elasticsearchRestClient;
        this.objectMapper = objectMapper;
    }

    /**
     * body có thể null, một chuỗi JSON có sẵn, hoặc một Map (sẽ được đổi thành
     * JSON).
     */
    public Response send(HttpMethod method, String uri, Object body) {
        try {
            RestClient.RequestBodySpec request = client.method(method).uri(uri).contentType(MediaType.APPLICATION_JSON);
            if (body != null) {
                request.body(body instanceof String text ? text : objectMapper.writeValueAsString(body));
            }
            return request.exchange((req, res) -> {
                String text = res.bodyTo(String.class);
                return new Response(res.getStatusCode().value(), text == null ? "" : text);
            });
        } catch (RestClientException e) {
            throw new IndexUnavailableException("Failed to reach Elasticsearch: " + e.getMessage());
        }
    }

    public Response send(HttpMethod method, String uri) {
        return send(method, uri, null);
    }

    /** Ném lỗi nếu mã trạng thái không phải 2xx. */
    public Response require(Response response, String action) {
        if (!response.ok()) {
            throw new IndexUnavailableException(
                    "Elasticsearch returned an error while " + action + ": HTTP " + response.status() + " "
                            + response.body());
        }
        return response;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> json(Response response) {
        if (response.body().isBlank()) {
            return Map.of();
        }
        return objectMapper.readValue(response.body(), Map.class);
    }

    public String toJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
