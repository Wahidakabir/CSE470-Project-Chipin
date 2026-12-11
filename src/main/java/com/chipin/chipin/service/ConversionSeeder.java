package com.chipin.chipin.service;

import com.chipin.chipin.model.AnomalyRuleSetting;
import com.chipin.chipin.model.ConversionCap;
import com.chipin.chipin.model.ConversionRate;
import com.chipin.chipin.repository.AnomalyRuleSettingRepository;
import com.chipin.chipin.repository.ConversionCapRepository;
import com.chipin.chipin.repository.ConversionRateRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// Adds the starting rate, the caps and the conversion anomaly threshold the first time the app runs.
@Component
public class ConversionSeeder implements ApplicationRunner {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 1, 1, 0, 0);

    private final ConversionRateRepository rates;
    private final ConversionCapRepository caps;
    private final AnomalyRuleSettingRepository settings;

    public ConversionSeeder(ConversionRateRepository rates, ConversionCapRepository caps,
                            AnomalyRuleSettingRepository settings) {
        this.rates = rates;
        this.caps = caps;
        this.settings = settings;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (rates.findAll().isEmpty()) {
            ConversionRate r = new ConversionRate();
            r.setRateBdtPerCredit(new BigDecimal("1.0000"));
            r.setEffectiveFrom(FROM);
            r.setSetBy("system");
            r.setCreatedAt(FROM);
            rates.save(r);
        }
        if (caps.findAll().isEmpty()) {
            cap("NEW", 100, 500);
            cap("TRUSTED", 300, 1500);
            cap("HIGH_TRUST", 1000, 5000);
        }
        if (settings.findByRuleName(ConversionCountRule.NAME).isEmpty()) {
            AnomalyRuleSetting s = new AnomalyRuleSetting();
            s.setRuleName(ConversionCountRule.NAME);
            s.setThresholdValue(new BigDecimal("3"));
            s.setEnabled(true);
            s.setEffectiveFrom(FROM);
            s.setDescription("More than this many conversions in one day are flagged.");
            settings.save(s);
        }
    }

    private void cap(String tier, int daily, int monthly) {
        ConversionCap c = new ConversionCap();
        c.setTier(tier);
        c.setDailyCredits(daily);
        c.setMonthlyCredits(monthly);
        caps.save(c);
    }
}