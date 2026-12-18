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
        seed("REUSED_PROOF", "0",
                "A payment proof file already used in this many earlier claims is flagged.");
        seed("DUPLICATE_EXPENSE", "1",
                "More than this many other expenses with the same payer, amount and day are flagged.");
        seed("OUTLIER_EXPENSE", "3",
                "A bill larger than this many times the group's typical bill is flagged.");
        seed("LEDGER_MISMATCH", "0.01",
                "Bill shares that differ from the bill total by more than this amount are flagged.");
        seed("APPROVAL_RING", "3",
                "Two members approving each other's proposals this many times within 30 days is flagged.");
        seed("PLANTING_BURST", "5", 
                       "Flags the planting batch that makes a member exceed the allowed number of batches within 10 minutes." );
        seed("PLANTING_FASTER_THAN_EARNING", "1",
                "Flags a planting batch that spends more credits than the member earned in the 24 hours before it.");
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