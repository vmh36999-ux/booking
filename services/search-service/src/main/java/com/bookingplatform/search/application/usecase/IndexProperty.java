package com.bookingplatform.search.application.usecase;

import com.bookingplatform.events.property.PropertySnapshot;
import com.bookingplatform.search.application.coordination.SearchMutationLock;
import com.bookingplatform.search.domain.model.EventVersions;
import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.PropertyDocument;
import com.bookingplatform.search.domain.port.PropertyIndex;
import com.bookingplatform.search.domain.port.SignalStore;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * PropertyPublished và PropertyUpdated: ghi khách sạn vào index (upsert theo
 * propertyId). IDEMPOTENT.
 *
 * Giá: pricing-service mới là nơi giữ giá thật. Nên nếu đã có giá do pricing
 * báo (trong SignalStore) thì dùng giá đó thay cho
 * giá trong ảnh chụp. Vì giá có thể đến TRƯỚC hoặc SAU hoặc ĐÚNG LÚC với sự
 * kiện đăng, ta kiểm tra lại giá một lần nữa
 * sau khi ghi: nếu có giá mới hơn vừa xuất hiện thì áp luôn. Thứ tự nào cũng
 * cho cùng kết quả.
 */
@Service
public class IndexProperty {
    private final PropertyIndex index;
    private final SignalStore signals;
    private final Clock clock;
    private final SearchMutationLock mutationLock;

    public IndexProperty(PropertyIndex index, SignalStore signals, Clock clock, SearchMutationLock mutationLock) {
        this.index = index;
        this.signals = signals;
        this.clock = clock;
        this.mutationLock = mutationLock;

    }

    public void handle(PropertySnapshot snapshot, Instant occurredAt) {
        // UUID id = snapshot.propertyId();
        // long version = EventVersions.of(occurredAt);

        // Optional<PriceSignal> before = signals.findPrice(id);
        // index.upsert(id, PropertyDocument.toSource(snapshot, before.orElse(null),
        // clock.instant()), version);

        // Optional<PriceSignal> after = signals.findPrice(id);
        // boolean newerPriceAppeared = after.isPresent()
        // && (before.isEmpty() || after.get().version() > before.get().version());
        // if (newerPriceAppeared) {
        // index.applyPrice(id, after.get());
        // }
        try (SearchMutationLock.Guard ignored = mutationLock.forMutation()) {
            UUID id = snapshot.propertyId();
            long version = EventVersions.of(occurredAt);
            Optional<PriceSignal> before = signals.findPrice(id);
            index.upsert(id, PropertyDocument.toSource(snapshot, before.orElse(null), clock.instant()), version);
            Optional<PriceSignal> after = signals.findPrice(id);
            boolean newerPriceAppeared = after.isPresent()
                    && (before.isEmpty()
                            || after.get().version() > before.get().version());

            if (newerPriceAppeared) {
                index.applyPrice(id, after.get());
            }
        }
    }
}
