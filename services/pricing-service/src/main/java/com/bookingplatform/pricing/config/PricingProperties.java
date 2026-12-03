package com.bookingplatform.pricing.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * app.pricing.* : thời hạn báo giá, thuế, phí dịch vụ và số đêm tối đa.
 * Thuế và phí tính bằng basis points (1 basis point là 0,01%): 1000 là 10%, 500
 * là 5%.
 */
@ConfigurationProperties(prefix = "app.pricing")
public record PricingProperties(
        @DefaultValue("15m") Duration quoteTtl,
        @DefaultValue("1000") int taxBasisPoints,
        @DefaultValue("500") int serviceFeeBasisPoints,
        @DefaultValue("30") int maxNights) {
}
