package com.bookingplatform.pricing.unit;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookingplatform.pricing.domain.pricing.AppliedRule;
import com.bookingplatform.pricing.domain.pricing.LongStayDiscountRule;
import com.bookingplatform.pricing.domain.pricing.NightLine;
import com.bookingplatform.pricing.domain.pricing.PriceRule;
import com.bookingplatform.pricing.domain.pricing.PricingEngine;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import com.bookingplatform.pricing.domain.pricing.SeasonRule;
import com.bookingplatform.pricing.domain.pricing.StayContext;
import com.bookingplatform.pricing.domain.pricing.WeekendSurchargeRule;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Bài test quan trọng nhất của tuần: các quy tắc giá chồng nhau theo đúng ưu
 * tiên.
 * Lịch dùng trong test (2026): 14/12 là thứ Hai, 17/12 là thứ Năm, 18/12 là thứ
 * Sáu, 19/12 là thứ Bảy,
 * 24/12 là thứ Năm, 25/12 là thứ Sáu, 26/12 là thứ Bảy.
 */
class PricingEngineTest {

    private final PricingEngine engine = new PricingEngine();

    private final LocalDate monday = LocalDate.of(2026, 12, 14);
    private final LocalDate thursday = LocalDate.of(2026, 12, 17);
    private final LocalDate friday = LocalDate.of(2026, 12, 18);
    private final LocalDate dec23 = LocalDate.of(2026, 12, 23);
    private final LocalDate dec24 = LocalDate.of(2026, 12, 24);
    private final LocalDate dec26 = LocalDate.of(2026, 12, 26);

    private List<NightLine> price(LocalDate checkIn, int nights, List<PriceRule> rules) {
        return engine.priceNights(new StayContext(checkIn, checkIn.plusDays(nights)), night -> 1_000_000L, rules);
    }

    private static List<Long> finals(List<NightLine> lines) {
        return lines.stream().map(NightLine::finalAmountMinor).toList();
    }

    // ----------------------------------------------------------------- cơ bản

    @Test
    void withoutRulesEveryNightCostsTheBasePrice() {
        List<NightLine> lines = price(monday, 3, List.of());

        assertThat(finals(lines)).containsExactly(1_000_000L, 1_000_000L, 1_000_000L);
        assertThat(lines).allSatisfy(line -> assertThat(line.appliedRules()).isEmpty());
        assertThat(lines.get(0).night()).isEqualTo(monday);
    }

    @Test
    void aNightsOwnBasePriceCanDifferFromTheOthers() {
        List<NightLine> lines = engine.priceNights(new StayContext(monday, monday.plusDays(3)),
                night -> night.equals(monday.plusDays(1)) ? 1_500_000L : 1_000_000L, List.of());

        assertThat(finals(lines)).containsExactly(1_000_000L, 1_500_000L, 1_000_000L);
        assertThat(lines.get(1).baseAmountMinor()).isEqualTo(1_500_000L);
    }

    @Test
    void theCheckOutDayIsNotCharged() {
        List<NightLine> lines = price(friday, 1, List.of(new WeekendSurchargeRule(10, 2000)));

        assertThat(lines).hasSize(1);
        assertThat(finals(lines)).as("chỉ đêm thứ Sáu, không tính thứ Bảy là ngày trả phòng")
                .containsExactly(1_200_000L);
    }

    // ----------------------------------------------------------------- từng loại
    // quy tắc

    @Test
    void weekendRuleOnlyTouchesFridayAndSaturdayNights() {
        List<NightLine> lines = price(thursday, 3, List.of(new WeekendSurchargeRule(20, 2000))); // Thu, Fri, Sat

        assertThat(finals(lines)).containsExactly(1_000_000L, 1_200_000L, 1_200_000L);
    }

    @Test
    void seasonRuleCoversEveryNightInsideTheSeasonIncludingBothEnds() {
        List<PriceRule> rules = List.of(new SeasonRule(10, 5000, dec24, dec26));

        List<NightLine> lines = price(dec23, 5, rules); // 23, 24, 25, 26, 27

        assertThat(finals(lines)).containsExactly(1_000_000L, 1_500_000L, 1_500_000L, 1_500_000L, 1_000_000L);
    }

    @Test
    void longStayDiscountAppliesToEveryNightOnlyWhenTheStayIsLongEnough() {
        List<PriceRule> rules = List.of(new LongStayDiscountRule(30, 1000, 7));

        assertThat(finals(price(monday, 6, rules))).as("6 đêm: chưa đủ").allMatch(amount -> amount == 1_000_000L);
        assertThat(finals(price(monday, 7, rules))).as("7 đêm: giảm 10% mọi đêm").hasSize(7)
                .allMatch(amount -> amount == 900_000L);
    }

    // ----------------------------------------------------------------- chồng nhau
    // và ưu tiên

    @Test
    void rulesStackOnTheCurrentPriceInPriorityOrder() {
        List<PriceRule> rules = List.of(
                new WeekendSurchargeRule(20, 2000),
                new SeasonRule(10, 5000, dec24, dec26)); // cố ý liệt kê ngược thứ tự ưu tiên

        List<NightLine> lines = price(dec24, 3, rules); // Thu 24, Fri 25, Sat 26

        assertThat(finals(lines)).containsExactly(1_500_000L, 1_800_000L, 1_800_000L);
        assertThat(lines.get(1).appliedRules())
                .as("mùa (ưu tiên 10) chạy trước, rồi mới đến cuối tuần (ưu tiên 20)")
                .containsExactly(new AppliedRule(RuleType.SEASON, 5000), new AppliedRule(RuleType.WEEKEND, 2000));
        assertThat(lines.get(0).appliedRules()).containsExactly(new AppliedRule(RuleType.SEASON, 5000));
    }

    @Test
    void priorityChangesTheResultBecauseEachStepRoundsTheAmount() {
        // Giá gốc 101. Thứ Sáu 18/12. Cuối tuần +50% và "mùa" -50%.
        List<PriceRule> weekendFirst = List.of(new WeekendSurchargeRule(10, 5000),
                new SeasonRule(20, -5000, friday, friday));
        List<PriceRule> seasonFirst = List.of(new WeekendSurchargeRule(20, 5000),
                new SeasonRule(10, -5000, friday, friday));
        StayContext oneNight = new StayContext(friday, friday.plusDays(1));

        long a = engine.priceNights(oneNight, night -> 101L, weekendFirst).get(0).finalAmountMinor();
        long b = engine.priceNights(oneNight, night -> 101L, seasonFirst).get(0).finalAmountMinor();

        assertThat(a).as("101 → 151,5 → 152 → 76").isEqualTo(76);
        assertThat(b).as("101 → 50,5 → 51 → 76,5 → 77").isEqualTo(77);
    }

    @Test
    void equalPrioritiesKeepTheOrderTheyWereGivenSoTheResultIsStillDeterministic() {
        StayContext oneNight = new StayContext(friday, friday.plusDays(1));
        List<PriceRule> weekendThenSeason = List.of(new WeekendSurchargeRule(10, 5000),
                new SeasonRule(10, -5000, friday, friday));
        List<PriceRule> seasonThenWeekend = List.of(new SeasonRule(10, -5000, friday, friday),
                new WeekendSurchargeRule(10, 5000));

        assertThat(engine.priceNights(oneNight, night -> 101L, weekendThenSeason).get(0).finalAmountMinor())
                .isEqualTo(76);
        assertThat(engine.priceNights(oneNight, night -> 101L, seasonThenWeekend).get(0).finalAmountMinor())
                .isEqualTo(77);
    }

    @Test
    void overlappingSeasonsLetTheHighestPriorityWinAndTheOtherIsSkipped() {
        // Tết +50% (ưu tiên 10) 24-26/12 và mùa hè +20% (ưu tiên 20) cả tháng 12
        List<PriceRule> rules = List.of(
                new SeasonRule(20, 2000, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
                new SeasonRule(10, 5000, dec24, dec26));

        List<NightLine> lines = price(dec24, 2, rules);

        assertThat(finals(lines)).as("không cộng dồn thành +70% hay +80%").containsExactly(1_500_000L, 1_500_000L);
        assertThat(lines.get(0).appliedRules()).containsExactly(new AppliedRule(RuleType.SEASON, 5000));
    }

    @Test
    void theLowerPriorityOverlappingSeasonStillAppliesOutsideTheWinnersDates() {
        List<PriceRule> rules = List.of(
                new SeasonRule(20, 2000, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)),
                new SeasonRule(10, 5000, dec24, dec26));

        List<NightLine> lines = price(dec23, 2, rules); // 23/12 chỉ có mùa hè; 24/12 có cả hai mùa

        assertThat(finals(lines)).containsExactly(1_200_000L, 1_500_000L);
    }

    @Test
    void overlappingLongStayDiscountsLetTheHighestPriorityWin() {
        // Ở 8 đêm khớp cả "3 đêm giảm 5%" (ưu tiên 20) và "7 đêm giảm 10%" (ưu tiên 10)
        List<PriceRule> rules = List.of(new LongStayDiscountRule(20, 500, 3), new LongStayDiscountRule(10, 1000, 7));

        List<NightLine> lines = price(monday, 8, rules);

        assertThat(finals(lines)).hasSize(8).allMatch(amount -> amount == 900_000L);
        assertThat(lines.get(0).appliedRules()).containsExactly(new AppliedRule(RuleType.LONG_STAY, -1000));
    }

    @Test
    void aSurchargeThenADiscountCompoundOnTheCurrentPrice() {
        List<PriceRule> rules = List.of(new WeekendSurchargeRule(10, 2000), new LongStayDiscountRule(20, 500, 3));

        List<NightLine> lines = price(friday, 3, rules); // Fri, Sat, Sun

        assertThat(finals(lines)).as("thứ Sáu và thứ Bảy: 1.000.000 → 1.200.000 → 1.140.000; Chủ nhật: 950.000")
                .containsExactly(1_140_000L, 1_140_000L, 950_000L);
    }

    @Test
    void allThreeKindsOfRulesTogether() {
        List<PriceRule> rules = List.of(
                new SeasonRule(10, 5000, dec24, dec26),
                new WeekendSurchargeRule(20, 2000),
                new LongStayDiscountRule(30, 500, 3));

        List<NightLine> lines = price(LocalDate.of(2026, 12, 25), 3, rules); // Fri 25, Sat 26, Sun 27

        assertThat(finals(lines)).containsExactly(1_710_000L, 1_710_000L, 950_000L);
        assertThat(lines.get(0).appliedRules()).containsExactly(
                new AppliedRule(RuleType.SEASON, 5000), new AppliedRule(RuleType.WEEKEND, 2000),
                new AppliedRule(RuleType.LONG_STAY, -500));
        assertThat(lines.get(2).appliedRules()).as("Chủ nhật 27/12 chỉ được giảm ở lại lâu")
                .containsExactly(new AppliedRule(RuleType.LONG_STAY, -500));
    }

    @Test
    void theSameInputAlwaysGivesTheSameOutput() {
        List<PriceRule> rules = List.of(
                new SeasonRule(10, 5000, dec24, dec26), new WeekendSurchargeRule(20, 2000),
                new LongStayDiscountRule(30, 500, 3));

        assertThat(price(LocalDate.of(2026, 12, 25), 3, rules)).isEqualTo(price(LocalDate.of(2026, 12, 25), 3, rules));
    }
}
