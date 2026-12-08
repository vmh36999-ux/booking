package com.bookingplatform.search.domain.port;

import com.bookingplatform.search.domain.model.PriceSignal;
import com.bookingplatform.search.domain.model.SearchPage;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Index khách sạn. Mọi thao tác GHI đều IDEMPOTENT và an toàn khi sự kiện đến
 * trùng hoặc sai thứ tự.
 */
public interface PropertyIndex {
    /**
     * Thêm hoặc thay tài liệu khách sạn. Bản có "version" không lớn hơn bản đang có
     * (cũ hơn hoặc trùng) bị bỏ qua.
     */
    void upsert(UUID propertyId, Map<String, Object> source, long version);

    /**
     * Xóa tài liệu khách sạn. Không có thì thôi. Cũng theo số phiên bản: lệnh xóa
     * cũ không xóa nhầm bản đăng mới.
     */
    void delete(UUID propertyId, long version);

    /**
     * Cập nhật giá trên tài liệu đã có. Trả false nếu khách sạn chưa có trong
     * index. Giá cũ hơn giá đang có bị bỏ qua.
     */
    boolean applyPrice(UUID propertyId, PriceSignal price);

    Optional<Map<String, Object>> findSource(UUID propertyId);

    /** Tìm kiếm đơn giản cho công cụ quản trị (tìm kiếm đầy đủ làm ở tuần 9). */
    SearchPage search(String text, String city, int size);
}
