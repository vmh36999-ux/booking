package com.bookingplatform.search.domain.exception;

/**
 * Index đích của lần reindex đã tồn tại: đang có một lần reindex khác chạy. Sẽ
 * thành 409 REINDEX_IN_PROGRESS.
 */
public class ReindexInProgressException extends RuntimeException {
    public ReindexInProgressException() {
        super("Another reindex operation is already in progress.");
    }

    public ReindexInProgressException(String index) {
        super("Index " + index
                + " already exists: another reindex may be in progress.");
    }
}
