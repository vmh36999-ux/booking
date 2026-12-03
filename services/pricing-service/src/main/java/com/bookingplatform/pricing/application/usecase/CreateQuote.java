package com.bookingplatform.pricing.application.usecase;

import com.bookingplatform.pricing.config.PricingProperties;
import com.bookingplatform.pricing.domain.exception.InvalidRangeException;
import com.bookingplatform.pricing.domain.exception.RatePlanNotFoundException;
import com.bookingplatform.pricing.domain.exception.RoomTypeNotFoundException;
import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import com.bookingplatform.pricing.domain.model.Quote;
import com.bookingplatform.pricing.domain.model.QuoteCommand;
import com.bookingplatform.pricing.domain.model.RatePlan;
import com.bookingplatform.pricing.domain.port.DailyRateRepository;
import com.bookingplatform.pricing.domain.port.PriceRuleRepository;
import com.bookingplatform.pricing.domain.port.QuoteStore;
import com.bookingplatform.pricing.domain.port.RatePlanRepository;
import com.bookingplatform.pricing.domain.pricing.NightLine;
import com.bookingplatform.pricing.domain.pricing.PriceRule;
import com.bookingplatform.pricing.domain.pricing.PricingEngine;
import com.bookingplatform.pricing.domain.pricing.QuoteTotals;
import com.bookingplatform.pricing.domain.pricing.StayContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tạo báo giá: lấy rate plan, giá riêng từng đêm và quy tắc giá, nhờ
 * PricingEngine tính giá từng đêm,
 * cộng thuế và phí, rồi LƯU báo giá vào Redis với TTL để booking-service chốt
 * giá sau này.
 *
 * Cùng đầu vào (cùng dữ liệu giá) cho cùng số tiền. Chỉ quoteId và thời điểm là
 * mới mỗi lần.
 */
@Service
public class CreateQuote {

    private final RatePlanRepository plans;
    private final DailyRateRepository dailyRates;
    private final PriceRuleRepository rules;
    private final QuoteStore store;
    private final PricingProperties properties;
    private final Clock clock;
    private final PricingEngine engine = new PricingEngine();

    public CreateQuote(RatePlanRepository plans, DailyRateRepository dailyRates, PriceRuleRepository rules,
            QuoteStore store, PricingProperties properties, Clock clock) {
        this.plans = plans;
        this.dailyRates = dailyRates;
        this.rules = rules;
        this.store = store;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Quote execute(QuoteCommand command) {
        Instant now = clock.instant();
        validate(command, now);

        RatePlan plan = resolvePlan(command);
        Map<LocalDate, Long> overrides = dailyRates.findAmounts(plan.id(), command.checkIn(), command.checkOut());
        List<PriceRule> priceRules = rules.findByRatePlan(plan.id()).stream().map(PriceRuleDefinition::toRule).toList();

        StayContext stay = new StayContext(command.checkIn(), command.checkOut());
        List<NightLine> lines = engine.priceNights(stay, night -> overrides.getOrDefault(night, plan.baseAmountMinor()),
                priceRules);

        long perRoom = lines.stream().mapToLong(NightLine::finalAmountMinor).sum();
        long subtotal = Math.multiplyExact(perRoom, (long) command.rooms());
        QuoteTotals totals = QuoteTotals.of(subtotal, properties.serviceFeeBasisPoints(), properties.taxBasisPoints());

        Quote quote = new Quote(
                UUID.randomUUID(), command.roomTypeId(), plan.id(), plan.name(), plan.cancellationPolicy(),
                plan.cancellationPolicy().freeCancellationUntil(command.checkIn()), plan.currency(),
                command.checkIn(), command.checkOut(), stay.nights(), command.rooms(), command.guests(), lines,
                totals.subtotalMinor(), totals.serviceFeeMinor(), totals.taxMinor(), totals.totalMinor(),
                now, now.plus(properties.quoteTtl()));
        store.save(quote, properties.quoteTtl());
        return quote;
    }

    /**
     * Không chỉ rõ rate plan thì dùng rate plan mặc định. Rate plan chỉ rõ phải
     * thuộc ĐÚNG loại phòng này.
     */
    private RatePlan resolvePlan(QuoteCommand command) {
        if (command.ratePlanId() == null) {
            return plans.findDefaultByRoomType(command.roomTypeId()).orElseThrow(RoomTypeNotFoundException::new);
        }
        return plans.findById(command.ratePlanId())
                .filter(p -> p.roomTypeId().equals(command.roomTypeId()))
                .orElseThrow(RatePlanNotFoundException::new);
    }

    private void validate(QuoteCommand command, Instant now) {
        if (!command.checkOut().isAfter(command.checkIn())) {
            throw new InvalidRangeException("Check-out date must be after check-in date");
        }
        if (ChronoUnit.DAYS.between(command.checkIn(), command.checkOut()) > properties.maxNights()) {
            throw new InvalidRangeException("Maximum of " + properties.maxNights() + " nights per quote");
        }
        if (command.checkIn().isBefore(LocalDate.ofInstant(now, ZoneOffset.UTC))) {
            throw new InvalidRangeException("Check-in date cannot be in the past");
        }
    }
}
