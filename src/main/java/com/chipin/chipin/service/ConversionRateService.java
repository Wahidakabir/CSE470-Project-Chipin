package com.chipin.chipin.service;

import com.chipin.chipin.model.ConversionRate;
import com.chipin.chipin.repository.ConversionRateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Comparator;

// Feature 19: the BDT-per-credit rate. A new rate is a new row, so old conversions keep their rate.
@Service
public class ConversionRateService {

    private final ConversionRateRepository rates;
    private final VerificationAuthorizationService auth;

    public ConversionRateService(ConversionRateRepository rates, VerificationAuthorizationService auth) {
        this.rates = rates;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public BigDecimal currentRate(LocalDateTime now) {
        return rates.findAll().stream()
                .filter(r -> !r.getEffectiveFrom().isAfter(now))
                .max(Comparator.comparing(ConversionRate::getEffectiveFrom))
                .map(ConversionRate::getRateBdtPerCredit)
                .orElseThrow(() -> new IllegalStateException("No conversion rate is set yet."));
    }

    @Transactional
    public ConversionRate setRate(String adminId, BigDecimal rate, LocalDateTime now) {
        auth.checkAdmin(adminId);
        if (rate == null || rate.signum() <= 0 || rate.compareTo(new BigDecimal("1000")) > 0) {
            throw new IllegalArgumentException("The rate must be more than 0 and at most 1000 BDT per credit.");
        }
        ConversionRate row = new ConversionRate();
        row.setRateBdtPerCredit(rate.setScale(4, RoundingMode.HALF_UP));
        row.setEffectiveFrom(now);
        row.setSetBy(adminId.trim());
        row.setCreatedAt(now);
        return rates.save(row);
    }
}