package com.bookingplatform.search.api.controller;

import com.bookingplatform.search.application.usecase.QueryIndex;
import com.bookingplatform.search.application.usecase.ReindexProperties;
import com.bookingplatform.search.domain.model.IndexInfo;
import com.bookingplatform.search.domain.model.ReindexResult;
import com.bookingplatform.search.domain.model.SearchPage;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Công cụ QUẢN TRỊ index (cần vai trò ADMIN). Gọi thẳng service ở cổng 8085,
 * không đi qua gateway.
 * Tìm kiếm cho khách (lọc, sắp xếp, theo vị trí...) làm ở tuần 9 tại
 * /api/v1/search.
 */
@RestController
@RequestMapping("/api/v1/admin/search")
public class AdminSearchController {

    private final QueryIndex queryIndex;
    private final ReindexProperties reindexProperties;

    public AdminSearchController(QueryIndex queryIndex, ReindexProperties reindexProperties) {
        this.queryIndex = queryIndex;
        this.reindexProperties = reindexProperties;
    }

    @GetMapping("/index")
    public IndexInfo info() {
        return queryIndex.info();
    }

    @GetMapping("/properties")
    public SearchPage search(@RequestParam(required = false) String q,
            @RequestParam(required = false) String city,
            @RequestParam(defaultValue = "20") int size) {
        return queryIndex.search(q, city, size);
    }

    @GetMapping("/properties/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        return queryIndex.get(id);
    }

    /**
     * Reindex không downtime. Trả về khi đã xong (có thể mất vài giây đến vài phút
     * tùy số khách sạn).
     */
    @PostMapping("/reindex")
    public ReindexResult reindex() {
        return reindexProperties.execute();
    }
}
