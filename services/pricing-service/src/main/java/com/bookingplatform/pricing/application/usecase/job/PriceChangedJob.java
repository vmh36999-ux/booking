package com.bookingplatform.pricing.application.usecase.job;

import com.bookingplatform.pricing.application.usecase.PublishPriceChanges;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chạy định kỳ (mặc định mỗi 5 giây): phát PriceChanged cho các khách sạn có
 * giá đổi.
 * Chạy nhiều bản service cùng lúc không sao: FOR UPDATE SKIP LOCKED chia các
 * khách sạn cho từng bản.
 * (Không cần ShedLock như job hết hạn ở inventory vì ở đây việc chia đã nằm sẵn
 * trong câu SQL.)
 */
@Component
@ConditionalOnProperty(name = "app.pricing.price-changed.enabled", havingValue = "true", matchIfMissing = true)
public class PriceChangedJob {

    private static final Logger log = LoggerFactory.getLogger(PriceChangedJob.class);

    private final PublishPriceChanges publishPriceChanges;

    public PriceChangedJob(PublishPriceChanges publishPriceChanges) {
        this.publishPriceChanges = publishPriceChanges;
    }

    @Scheduled(fixedDelayString = "${app.pricing.price-changed.interval:PT5S}")
    public void run() {
        try {
            int published = publishPriceChanges.execute();
            if (published > 0) {
                log.info("Published {} PriceChanged event(s)", published);
            }
        } catch (Exception e) {
            log.warn("Failed to publish PriceChanged, will retry on next run: {}", e.toString());
        }
    }
}
