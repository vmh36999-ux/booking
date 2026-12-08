package com.bookingplatform.search.domain.model;

/**
 * Kết quả một lần reindex: từ index nào sang index nào, số tài liệu đã chép,
 * thời gian.
 */
public record ReindexResult(String fromIndex, String toIndex, long copied, long tookMillis) {
}
