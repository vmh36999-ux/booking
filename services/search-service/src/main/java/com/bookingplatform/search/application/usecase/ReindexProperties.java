package com.bookingplatform.search.application.usecase;

import com.bookingplatform.search.domain.model.ReindexResult;
import com.bookingplatform.search.domain.port.IndexAdmin;
import org.springframework.stereotype.Service;

/** Reindex không downtime (xem EsIndexAdmin để biết từng bước). */
@Service
public class ReindexProperties {

    private final IndexAdmin admin;

    public ReindexProperties(IndexAdmin admin) {
        this.admin = admin;
    }

    public ReindexResult execute() {
        return admin.reindex();
    }
}
