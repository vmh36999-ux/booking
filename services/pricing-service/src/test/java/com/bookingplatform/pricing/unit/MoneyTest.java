package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookingplatform.pricing.domain.pricing.Money;
import org.junit.jupiter.api.Test;

class MoneyTest {

    @Test
    void adjustsByAPercentageGivenInBasisPoints() {
        assertThat(Money.adjust(1_000_000, 2000)).as("+20%").isEqualTo(1_200_000);
        assertThat(Money.adjust(1_000_000, -1000)).as("-10%").isEqualTo(900_000);
        assertThat(Money.adjust(1_234, 0)).as("0% không đổi").isEqualTo(1_234);
    }

    @Test
    void roundsHalfUpAtTheSmallestUnit() {
        assertThat(Money.adjust(5, 5000)).as("7,5 làm tròn lên 8").isEqualTo(8);
        assertThat(Money.adjust(5, -5000)).as("2,5 làm tròn lên 3").isEqualTo(3);
        assertThat(Money.adjust(101, 5000)).as("151,5 làm tròn lên 152").isEqualTo(152);
        assertThat(Money.adjust(101, -5000)).as("50,5 làm tròn lên 51").isEqualTo(51);
        assertThat(Money.adjust(1_000_001, 2000)).as("1.200.001,2 làm tròn xuống").isEqualTo(1_200_001);
    }

    @Test
    void zeroStaysZero() {
        assertThat(Money.adjust(0, 2000)).isZero();
        assertThat(Money.percentOf(0, 500)).isZero();
    }

    @Test
    void refusesADiscountOfOneHundredPercentOrMore() {
        assertThatThrownBy(() -> Money.adjust(100, -10_000))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> Money.adjust(100, -20_000))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(Money.adjust(10_000, -9_999))
                .as("giảm 99,99% vẫn được")
                .isEqualTo(1);
    }

    @Test
    void percentOfIsExactWhenPossibleAndRoundsHalfUpOtherwise() {
        assertThat(Money.percentOf(1_000_000, 1000)).isEqualTo(100_000);
        assertThat(Money.percentOf(3, 1000)).as("0,3 làm tròn xuống").isZero();
        assertThat(Money.percentOf(5, 1000)).as("0,5 làm tròn lên").isEqualTo(1);
        assertThat(Money.percentOf(15, 1000)).as("1,5 làm tròn lên").isEqualTo(2);
    }

    @Test
    void handlesLargeAmountsWithoutLosingPrecision() {
        assertThat(Money.adjust(1_000_000_000_000L, 100_000)).as("giá tối đa, tăng 1000%")
                .isEqualTo(11_000_000_000_000L);
    }

    @Test
    void failsLoudlyInsteadOfOverflowingSilently() {
        assertThatThrownBy(() -> Money.adjust(Long.MAX_VALUE, 2000)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> Money.percentOf(Long.MAX_VALUE, 500)).isInstanceOf(ArithmeticException.class);
    }

    @Test
    void anAdjustmentThenItsInverseIsCloseButNotAlwaysEqualBecauseOfRounding() {
        long up = Money.adjust(101, 5000); // 152
        long back = Money.adjust(up, -5000); // 76
        assertThat(back).isNotEqualTo(101).isEqualTo(76);
    }
}
