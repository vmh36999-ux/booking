package com.bookingplatform.pricing.api.controller;

import com.bookingplatform.pricing.api.dto.DailyRateRequest;
import com.bookingplatform.pricing.api.dto.DailyRateResponse;
import com.bookingplatform.pricing.api.dto.PriceRuleRequest;
import com.bookingplatform.pricing.api.dto.PriceRuleResponse;
import com.bookingplatform.pricing.api.dto.RatePlanRequest;
import com.bookingplatform.pricing.api.dto.RatePlanResponse;
import com.bookingplatform.pricing.application.usecase.HostPriceRules;
import com.bookingplatform.pricing.application.usecase.HostRatePlans;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * API của HOST (cần vai trò HOST). hostId luôn lấy từ claim "sub" của JWT,
 * KHÔNG nhận từ client.
 */
@RestController
@RequestMapping("/api/v1/host/pricing")
public class HostPricingController {
    private final HostRatePlans ratePlans;
    private final HostPriceRules priceRules;

    public HostPricingController(HostRatePlans ratePlans, HostPriceRules priceRules) {
        this.ratePlans = ratePlans;
        this.priceRules = priceRules;
    }

    private static UUID hostId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    // ------------------------------------------------------------ rate plan
    @GetMapping("/room-types/{roomTypeId}/rate-plans")
    public List<RatePlanResponse> list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID roomTypeId) {
        return ratePlans.list(hostId(jwt), roomTypeId).stream().map(RatePlanResponse::from).toList();
    }

    @PostMapping("/room-types/{roomTypeId}/rate-plans")
    @ResponseStatus(HttpStatus.CREATED)
    public RatePlanResponse create(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID roomTypeId,
            @Valid @RequestBody RatePlanRequest request) {
        return RatePlanResponse.from(ratePlans.create(hostId(jwt), roomTypeId, request.name(),
                request.baseAmountMinor(), request.cancellationPolicy()));
    }

    @PutMapping("/rate-plans/{ratePlanId}")
    public RatePlanResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId,
            @Valid @RequestBody RatePlanRequest request) {
        return RatePlanResponse.from(ratePlans.update(hostId(jwt), ratePlanId, request.name(),
                request.baseAmountMinor(), request.cancellationPolicy()));
    }

    // ------------------------------------------------------------ giá theo ngày
    @PutMapping("/rate-plans/{ratePlanId}/daily-rates")
    public Map<String, Object> setDailyRates(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId,
            @Valid @RequestBody DailyRateRequest request) {
        int nights = ratePlans.setDailyRates(hostId(jwt), ratePlanId, request.from(), request.to(),
                request.amountMinor());
        return Map.of("nights", nights, "amountMinor", request.amountMinor());
    }

    @GetMapping("/rate-plans/{ratePlanId}/daily-rates")
    public List<DailyRateResponse> listDailyRates(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ratePlans.listDailyRates(hostId(jwt), ratePlanId, from, to).stream().map(DailyRateResponse::from)
                .toList();
    }

    @DeleteMapping("/rate-plans/{ratePlanId}/daily-rates")
    public Map<String, Object> clearDailyRates(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return Map.of("cleared", ratePlans.clearDailyRates(hostId(jwt), ratePlanId, from, to));
    }

    // ------------------------------------------------------------ quy tắc giá

    @GetMapping("/rate-plans/{ratePlanId}/rules")
    public List<PriceRuleResponse> listRules(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId) {
        return priceRules.list(hostId(jwt), ratePlanId).stream().map(PriceRuleResponse::from).toList();
    }

    @PostMapping("/rate-plans/{ratePlanId}/rules")
    @ResponseStatus(HttpStatus.CREATED)
    public PriceRuleResponse addRule(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId,
            @Valid @RequestBody PriceRuleRequest request) {
        return PriceRuleResponse.from(priceRules.add(hostId(jwt), ratePlanId, request.type(), request.priority(),
                request.percentBasisPoints(), request.minNights(), request.validFrom(), request.validTo()));
    }

    @DeleteMapping("/rate-plans/{ratePlanId}/rules/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRule(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID ratePlanId, @PathVariable UUID ruleId) {
        priceRules.delete(hostId(jwt), ratePlanId, ruleId);
    }
}
