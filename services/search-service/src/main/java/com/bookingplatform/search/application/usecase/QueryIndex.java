package com.bookingplatform.search.application.usecase;

import com.bookingplatform.search.domain.exception.PropertyNotIndexedException;
import com.bookingplatform.search.domain.model.IndexInfo;
import com.bookingplatform.search.domain.model.SearchPage;
import com.bookingplatform.search.domain.port.IndexAdmin;
import com.bookingplatform.search.domain.port.PropertyIndex;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Xem index (cho công cụ quản trị): tình trạng, một khách sạn, tìm kiếm đơn
 * giản.
 */
@Service
public class QueryIndex {
    private static final int MAX_SIZE = 100;
    private final PropertyIndex index;
    private final IndexAdmin admin;

    public QueryIndex(PropertyIndex index, IndexAdmin admin) {
        this.index = index;
        this.admin = admin;
    }

    public IndexInfo info() {
        return admin.info();
    }

    public Map<String, Object> get(UUID propertyId) {
        return index.findSource(propertyId).orElseThrow(PropertyNotIndexedException::new);
    }

    public SearchPage search(String text, String city, int size) {
        return index.search(text, city, Math.max(1, Math.min(size, MAX_SIZE)));
    }
}
