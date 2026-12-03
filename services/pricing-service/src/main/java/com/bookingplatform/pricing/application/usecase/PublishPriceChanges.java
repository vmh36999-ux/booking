package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.common.outbox.OutboxWriter;
import com.bookingplatform.common.web.CorrelationIdFilter;
import com.bookingplatform.events.EventEnvelope;
import com.bookingplatform.events.EventTypes;
import com.bookingplatform.events.Topics;
import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.pricing.domain.model.PriceFrom;
import com.bookingplatform.pricing.domain.port.PriceChangeTracker;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GOM thay đổi giá: mỗi khách sạn đang chờ trong "hộp thư chờ" được phát ĐÚNG
 * MỘT sự kiện PriceChanged,
 * dù giá đã đổi bao nhiêu lần kể từ lượt trước.
 *
 * Tất cả trong MỘT transaction: ghi các dòng outbox và xóa các dòng chờ cùng
 * thành công hoặc cùng hoàn tác,
 * nên không mất sự kiện và không phát đôi.
 */
@Service
public class PublishPriceChanges {
    private final PriceChangeTracker tracker;
    private final OutboxWriter outbox;
    private final Clock clock;
    private final int batchSize;

    public PublishPriceChanges(PriceChangeTracker tracker, OutboxWriter outbox, Clock clock,
            @Value("${app.pricing.price-changed.batch-size:100}") int batchSize) {
        this.tracker = tracker;
        this.outbox = outbox;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    /**
     * Trả về số event đã phát.
     */
    @Transactional
    public int execute() {
        List<UUID> pending = tracker.lockPending(batchSize);
        if (pending.isEmpty()) {
            return 0;
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        int published = 0;
        for (UUID propertyId : pending) {
            Optional<PriceFrom> priceFrom = tracker.priceFrom(propertyId, today);
            if (priceFrom.isEmpty()) {
                continue; // khách sạn chưa có rate plan nào: chưa có gì để báo
            }
            outbox.write(Topics.PRICING_EVENTS, EventEnvelope.of(
                    EventTypes.PRICE_CHANGED,
                    propertyId.toString(),
                    MDC.get(CorrelationIdFilter.MDC_KEY),
                    new PriceChanged(propertyId, priceFrom.get().amountMinor(), priceFrom.get().currency(),
                            clock.instant())));
            published++;
        }
        tracker.clear(pending);
        return published;
    }
}
