package com.bookingplatform.search.domain.model;

import java.util.List;

/** Tình trạng index: các alias đang trỏ vào index nào và số tài liệu. */
public record IndexInfo(String readAlias, List<String> readIndices, String writeAlias, List<String> writeIndices,
        long documentCount) {
}
