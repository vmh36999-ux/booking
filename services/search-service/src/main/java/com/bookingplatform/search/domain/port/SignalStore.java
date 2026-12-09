package com.bookingplatform.search.domain.port;

import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.PriceSignalEntry;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Nơi giữ "tín hiệu" của khách sạn (giá, sau này là đánh giá) ĐỘC LẬP với việc
 * khách sạn đã được đăng hay chưa.
 * Nhờ vậy giá do pricing-service báo TRƯỚC khi khách sạn được đăng không bị
 * mất.
 */
public interface SignalStore {

    Optional<PriceSignal> findPrice(UUID propertyId);

    /**
     * Lưu giá. Trả true nếu đây là giá MỚI HƠN giá đang có (đã lưu); false nếu cũ
     * hơn hoặc trùng (bỏ qua).
     */
    boolean savePrice(UUID propertyId, PriceSignal price);

    /**
     * Đọc toàn bộ giá mới nhất từ một PIT snapshot.
     */
    List<PriceSignalEntry> findAllPrices();
}
