package com.bookingplatform.search.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * app.search.* : địa chỉ Elasticsearch và tên các alias, index.
 *
 * readAlias : alias để TÌM KIẾM (properties). Luôn trỏ vào đúng MỘT index
 * (properties_v1, properties_v2...).
 * writeAlias : alias để GHI (properties_write). Bình thường trỏ vào cùng index;
 * khi reindex tạm trỏ vào CẢ HAI index.
 * signalsIndex : index nhỏ giữ giá (và sau này là đánh giá) của khách sạn, tách
 * riêng khỏi tài liệu khách sạn.
 * writeTargetsTtl: nhớ danh sách index đang ghi trong chừng này thời gian, để
 * khỏi hỏi Elasticsearch mỗi lần ghi.
 */
@ConfigurationProperties(prefix = "app.search")
public record SearchProperties(
        @DefaultValue("http://localhost:9200") String elasticsearchUri,
        @DefaultValue("properties") String readAlias,
        @DefaultValue("properties_write") String writeAlias,
        @DefaultValue("property_signals") String signalsIndex,
        @DefaultValue("PT2S") Duration writeTargetsTtl) {
}
