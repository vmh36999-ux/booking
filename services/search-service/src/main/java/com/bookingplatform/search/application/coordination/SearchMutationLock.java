package com.bookingplatform.search.application.coordination;

import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import org.springframework.stereotype.Component;

/**
 * Đồng bộ thao tác ghi dữ liệu với quá trình reindex.
 *
 * Nhiều writer có thể chạy đồng thời.
 * Khi reindex lấy exclusive lock, mọi writer phải chờ.
 */
@Component
public class SearchMutationLock {

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);

    /**
     * Dành cho các thao tác ghi thông thường.
     * Nhiều writer có thể cùng giữ khóa này.
     */
    public Guard forMutation() {
        return acquire(lock.readLock());
    }

    /**
     * Dành cho reindex.
     * Phải chờ tất cả writer hoàn tất và chặn writer mới.
     */
    public Guard forReindex() {
        return acquire(lock.writeLock());
    }

    private Guard acquire(Lock requestedLock) {
        requestedLock.lock();
        return requestedLock::unlock;
    }

    @FunctionalInterface
    public interface Guard extends AutoCloseable {
        @Override
        void close();
    }
}