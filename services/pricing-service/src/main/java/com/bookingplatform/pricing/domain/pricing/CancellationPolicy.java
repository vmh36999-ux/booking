package com.bookingplatform.pricing.domain.pricing;

import java.time.LocalDate;

/**
 * Chính sách hủy của một rate plan.
 *
 * Trước hạn miễn phí hủy thì hoàn 100%. Sau hạn thì hoàn
 * "refundPercentAfterDeadline" phần trăm.
 * Không hoàn tiền thì hoàn 0% bất cứ lúc nào. Booking-service (tuần 12) dùng
 * các con số này để tính hoàn tiền.
 */
public enum CancellationPolicy {

    NON_REFUNDABLE(false, 0, 0),
    FLEXIBLE(true, 1, 0),
    MODERATE(true, 5, 50),
    STRICT(true, 14, 0);

    private final boolean refundable;
    private final int freeCancellationDaysBefore;
    private final int refundPercentAfterDeadline;

    CancellationPolicy(boolean refundable, int freeCancellationDaysBefore, int refundPercentAfterDeadline) {
        this.refundable = refundable;
        this.freeCancellationDaysBefore = freeCancellationDaysBefore;
        this.refundPercentAfterDeadline = refundPercentAfterDeadline;
    }

    public boolean refundable() {
        return refundable;
    }

    public int refundPercentAfterDeadline() {
        return refundPercentAfterDeadline;
    }

    /** Ngày cuối cùng được hủy miễn phí, hoặc null nếu không hoàn tiền. */
    public LocalDate freeCancellationUntil(LocalDate checkIn) {
        return refundable ? checkIn.minusDays(freeCancellationDaysBefore) : null;
    }
}
