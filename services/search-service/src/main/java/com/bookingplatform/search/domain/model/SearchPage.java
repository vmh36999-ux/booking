package com.bookingplatform.search.domain.model;

import java.util.List;

/** Kết quả tìm kiếm: tổng số khách sạn khớp và các khách sạn đầu tiên. */
public record SearchPage(long total, List<IndexedProperty> hits) {
}
