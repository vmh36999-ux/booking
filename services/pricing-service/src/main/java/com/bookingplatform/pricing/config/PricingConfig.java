package com.bookingplatform.pricing.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(PricingProperties.class)
public class PricingConfig {

    /** Đồng hồ của ứng dụng. Tách riêng để test giả được giờ. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
