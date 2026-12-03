package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.model.DailyRate;
import java.time.LocalDate;

public record DailyRateResponse(LocalDate night, long amountMinor) {

    public static DailyRateResponse from(DailyRate rate) {
        return new DailyRateResponse(rate.night(), rate.amountMinor());
    }
}
