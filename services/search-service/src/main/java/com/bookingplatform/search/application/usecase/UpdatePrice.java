package com.bookingplatform.search.application.usecase;

import com.bookingplatform.events.pricing.PriceChanged;
import com.bookingplatform.search.application.coordination.SearchMutationLock;
import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.port.PropertyIndex;
import com.bookingplatform.search.domain.port.SignalStore;
import java.time.Instant;
import org.springframework.stereotype.Service;

/**
 * PriceChanged: lưu giá vào SignalStore (luôn luôn, kể cả khi khách sạn chưa
 * đăng) rồi cập nhật tài liệu nếu khách sạn đã có
 * trong index. Giá cũ hơn hoặc trùng với giá đang có thì bỏ qua cả hai bước.
 * IDEMPOTENT.
 */
@Service
public class UpdatePrice {
    private final PropertyIndex index;
    private final SignalStore signals;
    private final SearchMutationLock mutationLock;

    public UpdatePrice(PropertyIndex index, SignalStore signals, SearchMutationLock mutationLock) {
        this.index = index;
        this.signals = signals;
        this.mutationLock = mutationLock;
    }

    public void handle(PriceChanged event, Instant occurredAt) {
        try (SearchMutationLock.Guard ignored = mutationLock.forMutation()) {
            PriceSignal signal = new PriceSignal(
                    event.priceFromMinor(),
                    event.currency(),
                    EventVersions.of(occurredAt));

            // Giá cũ hơn hoặc trùng: đã được xử lý.
            if (!signals.savePrice(event.propertyId(), signal)) {
                return;
            }

            // Chưa đăng thì lưu signal để lúc đăng có thể lấy lại.
            index.applyPrice(event.propertyId(), signal);
        }
    }
}
