package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.pricing.domain.pricing.CancellationPolicy;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class CancellationPolicyTest {

    private final LocalDate checkIn = LocalDate.of(2026, 12, 20);

    @Test
    void freeCancellationDeadlineIsCountedBackFromCheckIn() {
        assertThat(CancellationPolicy.FLEXIBLE.freeCancellationUntil(checkIn)).isEqualTo(LocalDate.of(2026, 12, 19));
        assertThat(CancellationPolicy.MODERATE.freeCancellationUntil(checkIn)).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(CancellationPolicy.STRICT.freeCancellationUntil(checkIn)).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void nonRefundableHasNoFreeCancellationDate() {
        assertThat(CancellationPolicy.NON_REFUNDABLE.freeCancellationUntil(checkIn)).isNull();
    }

    @Test
    void onlyNonRefundableIsNotRefundable() {
        assertThat(CancellationPolicy.NON_REFUNDABLE.refundable()).isFalse();
        assertThat(CancellationPolicy.FLEXIBLE.refundable()).isTrue();
        assertThat(CancellationPolicy.MODERATE.refundable()).isTrue();
        assertThat(CancellationPolicy.STRICT.refundable()).isTrue();
    }

    @Test
    void refundPercentageAfterTheDeadline() {
        assertThat(CancellationPolicy.FLEXIBLE.refundPercentAfterDeadline()).isZero();
        assertThat(CancellationPolicy.MODERATE.refundPercentAfterDeadline()).isEqualTo(50);
        assertThat(CancellationPolicy.STRICT.refundPercentAfterDeadline()).isZero();
        assertThat(CancellationPolicy.NON_REFUNDABLE.refundPercentAfterDeadline()).isZero();
    }
}
