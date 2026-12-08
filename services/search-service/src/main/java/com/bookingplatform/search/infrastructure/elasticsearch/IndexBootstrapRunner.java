package com.bookingplatform.search.infrastructure.elasticsearch;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Lúc khởi động: tạo index và alias nếu chưa có. Elasticsearch chưa sẵn sàng
 * thì chỉ ghi cảnh báo (không làm service chết):
 * lần ghi đầu tiên sẽ tự tạo index (xem EsWriteTargets).
 */
@Component
@ConditionalOnProperty(name = "app.search.bootstrap", havingValue = "true", matchIfMissing = true)
public class IndexBootstrapRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IndexBootstrapRunner.class);

    private final EsIndexBootstrap bootstrap;

    public IndexBootstrapRunner(EsIndexBootstrap bootstrap) {
        this.bootstrap = bootstrap;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            bootstrap.ensure();
            log.info("Property index is ready");
        } catch (RuntimeException e) {
            log.warn("Failed to create index on startup (will retry on the first event): {}", e.getMessage());
        }
    }
}
