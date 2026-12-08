package com.bookingplatform.search.application.usecase;

import com.bookingplatform.events.pricing.PriceChanged;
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

    public UpdatePrice(PropertyIndex index, SignalStore signals) {
        this.index = index;
        this.signals = signals;
    }

    public void handle(PriceChanged event, Instant occurredAt) {
        PriceSignal signal = new PriceSignal(event.priceFromMinor(), event.currency(), EventVersions.of(occurredAt));
        // giá cũ hơn hoặc trùng: đã xử lý rồi
        if (!signals.savePrice(event.propertyId(), signal)) {
            return;
        }
        // chưa đăng thì bỏ qua; lúc đăng sẽ lấy giá từ SignalStore
        index.applyPrice(event.propertyId(), signal);
    }
}
