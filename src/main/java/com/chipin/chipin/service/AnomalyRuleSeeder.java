package com.chipin.chipin.service;

import com.chipin.chipin.model.AnomalyRuleSetting;
import com.chipin.chipin.repository.AnomalyRuleSettingRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// Adds the default thresholds the first time the app starts. Existing settings are never overwritten.
@Component
public class AnomalyRuleSeeder implements ApplicationRunner {

    private static final LocalDateTime FROM = LocalDateTime.of(2026, 1, 1, 0, 0);

    private final AnomalyRuleSettingRepository settings;

    public AnomalyRuleSeeder(AnomalyRuleSettingRepository settings) {
        this.settings = settings;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed("QUIZ_TOO_FAST", "1.5",
                "Quiz answers given faster than this many seconds are flagged.");
        seed("QUIZ_BURST", "5",
                "More than this many quiz sessions started within one hour are flagged.");
        seed("CREDIT_DAILY_CAP", "30",
                "Green credits earned in one day above this amount are flagged.");
    }

    private void seed(String ruleName, String value, String description) {
        if (!settings.findByRuleName(ruleName).isEmpty()) {
            return;
        }
        AnomalyRuleSetting s = new AnomalyRuleSetting();
        s.setRuleName(ruleName);
        s.setThresholdValue(new BigDecimal(value));
        s.setEnabled(true);
        s.setEffectiveFrom(FROM);
        s.setDescription(description);
        settings.save(s);
    }
}