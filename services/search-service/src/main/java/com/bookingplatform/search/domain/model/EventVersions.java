package com.bookingplatform.search.domain.model;

import java.time.Instant;

/**
 * Đổi thời điểm của sự kiện thành SỐ PHIÊN BẢN cho Elasticsearch (external
 * versioning).
 *
 * Số phiên bản là số micro-giây kể từ 1970. Sự kiện về cùng một khách sạn có
 * thời điểm tăng dần, nên:
 * - sự kiện mới hơn ghi đè sự kiện cũ;
 * - sự kiện CŨ HƠN đến muộn (đảo thứ tự) bị Elasticsearch từ chối, không ghi đè
 * dữ liệu mới;
 * - cùng MỘT sự kiện đến hai lần (trùng) bị từ chối ở lần hai: đây chính là
 * tính IDEMPOTENT, không cần bảng "đã xử lý" nào.
 */
public final class EventVersions {

    private EventVersions() {
    }

    public static long of(Instant occurredAt) {
        return Math.addExact(Math.multiplyExact(occurredAt.getEpochSecond(), 1_000_000L),
                occurredAt.getNano() / 1_000L);
    }
}
