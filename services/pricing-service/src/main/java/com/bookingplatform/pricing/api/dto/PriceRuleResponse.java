package com.bookingplatform.pricing.api.dto;

import com.bookingplatform.pricing.domain.model.PriceRuleDefinition;
import com.bookingplatform.pricing.domain.pricing.RuleType;
import java.time.LocalDate;
import java.util.UUID;

public record PriceRuleResponse(
        UUID id, RuleType type, int priority, int percentBasisPoints, Integer minNights, LocalDate validFrom,
        LocalDate validTo) {

    public static PriceRuleResponse from(PriceRuleDefinition r) {
        return new PriceRuleResponse(r.id(), r.type(), r.priority(), r.percentBasisPoints(), r.minNights(),
                r.validFrom(), r.validTo());
    }
}
