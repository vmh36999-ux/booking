package com.bookingplatform.search.domain.port;

import com.bookingplatform.search.domain.model.IndexInfo;
import com.bookingplatform.search.domain.model.ReindexResult;

public interface IndexAdmin {
    /** Tạo index đầu tiên và các alias nếu chưa có. Gọi nhiều lần không sao. */
    void ensureIndex();

    IndexInfo info();

    /** Reindex KHÔNG DOWNTIME sang index mới theo mapping hiện tại. */
    ReindexResult reindex();

    /**
     * Ép Elasticsearch làm mới để các thay đổi mới ghi tìm thấy ngay (dùng trong
     * test, không cần ở vận hành).
     */
    void refresh();

}
