package com.bookingplatform.search.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Nói chuyện với Elasticsearch bằng REST thuần (RestClient của Spring), không
 * dùng thư viện client của Elastic.
 * Lý do: thấy rõ từng lệnh gửi đi, và không phụ thuộc việc phiên bản client có
 * khớp phiên bản server hay không (xem ADR 0006).
 */
@Configuration
@EnableConfigurationProperties(SearchProperties.class)
public class ElasticsearchConfig {

    @Bean
    public RestClient elasticsearchRestClient(SearchProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1) // Elasticsearch nói HTTP/1.1
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofMinutes(10)); // reindex có thể chạy lâu
        return RestClient.builder()
                .baseUrl(properties.elasticsearchUri())
                .requestFactory(factory)
                .build();
    }

    @Bean
    public java.time.Clock clock() {
        return java.time.Clock.systemUTC();
    }
}
