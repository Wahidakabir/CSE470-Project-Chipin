package com.chipin.chipin.config;

import com.chipin.chipin.service.TrustPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// Builds the single TrustPolicy the whole app uses. Thresholds come from application.properties.
@Configuration
public class TrustPolicyConfig {

    @Bean
    public TrustPolicy trustPolicy(@Value("${chipin.trust.trusted-min:40}") int trustedMin,
                                   @Value("${chipin.trust.high-trust-min:75}") int highTrustMin) {
        return new TrustPolicy(trustedMin, highTrustMin);
    }
}