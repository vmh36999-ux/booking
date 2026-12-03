package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.pricing.domain.pricing.QuoteTotals;
import org.junit.jupiter.api.Test;

class QuoteTotalsTest {

    @Test
    void addsServiceFeeAndTaxOnTopOfTheRoomTotal() {
        QuoteTotals totals = QuoteTotals.of(3_000_000, 500, 1000);

        assertThat(totals.subtotalMinor()).isEqualTo(3_000_000);
        assertThat(totals.serviceFeeMinor()).as("5%").isEqualTo(150_000);
        assertThat(totals.taxMinor()).as("10%").isEqualTo(300_000);
        assertThat(totals.totalMinor()).isEqualTo(3_450_000);
    }

    @Test
    void roundsFeeAndTaxHalfUpSeparately() {
        QuoteTotals totals = QuoteTotals.of(15, 500, 1000);

        assertThat(totals.serviceFeeMinor()).as("0,75 làm tròn lên 1").isEqualTo(1);
        assertThat(totals.taxMinor()).as("1,5 làm tròn lên 2").isEqualTo(2);
        assertThat(totals.totalMinor()).isEqualTo(18);
    }

    @Test
    void aFreeStayHasNoFeeOrTax() {
        QuoteTotals totals = QuoteTotals.of(0, 500, 1000);

        assertThat(totals.totalMinor()).isZero();
    }
}
