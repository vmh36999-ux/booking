package com.bookingplatform.search.infrastructure.elasticsearch;

import com.bookingplatform.search.config.SearchProperties;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Danh sách index đang được GHI (các index mà alias ghi trỏ vào). Bình thường
 * là MỘT index.
 * Khi reindex là HAI index (cũ và mới): mọi thay đổi được ghi vào cả hai, nên
 * index mới không bỏ sót gì xảy ra trong lúc chép.
 *
 * Nhớ kết quả trong vài giây (writeTargetsTtl) để khỏi hỏi Elasticsearch mỗi
 * lần ghi. Mọi bản service đều đọc cùng
 * một alias nên cùng thấy thay đổi sau tối đa chừng ấy giây (reindex chờ lâu
 * hơn chừng ấy trước khi chép).
 */
@Component
public class EsWriteTargets {

    private final EsIndexBootstrap bootstrap;
    private final SearchProperties properties;

    private volatile List<String> cached = List.of();
    private volatile long cachedAtNanos;

    public EsWriteTargets(EsIndexBootstrap bootstrap, SearchProperties properties) {
        this.bootstrap = bootstrap;
        this.properties = properties;
    }

    public List<String> current() {
        long now = System.nanoTime();
        List<String> snapshot = cached;
        if (!snapshot.isEmpty() && now - cachedAtNanos < properties.writeTargetsTtl().toNanos()) {
            return snapshot;
        }
        List<String> fresh = bootstrap.indicesOf(properties.writeAlias());
        if (fresh.isEmpty()) {
            bootstrap.ensure();
            fresh = bootstrap.indicesOf(properties.writeAlias());
        }
        cached = fresh;
        cachedAtNanos = now;
        return fresh;
    }

    /** Quên kết quả đã nhớ để lần ghi tới hỏi lại. */
    public void invalidate() {
        cached = List.of();
    }

}
