package com.chipin.chipin.service;

import com.chipin.chipin.model.AnomalyRuleSetting;
import com.chipin.chipin.repository.AnomalyRuleSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.Optional;

/**
 * Reads thresholds. The active setting is the row with the latest effective_from
 * that is at or before the given time.
 */
@Service
public class AnomalyRuleSettingsService {

    private final AnomalyRuleSettingRepository settings;
    private final VerificationAuthorizationService auth;

    public AnomalyRuleSettingsService(AnomalyRuleSettingRepository settings,
                                      VerificationAuthorizationService auth) {
        this.settings = settings;
        this.auth = auth;
    }

    public Optional<AnomalyRuleSetting> activeSetting(String ruleName, LocalDateTime now) {
        return settings.findByRuleName(ruleName).stream()
                .filter(s -> !s.getEffectiveFrom().isAfter(now))
                .max(Comparator.comparing(AnomalyRuleSetting::getEffectiveFrom));
    }

    // Adds a new row. Existing rows and the flags that used them are left untouched.
    @Transactional
    public AnomalyRuleSetting changeThreshold(String adminId, String ruleName, BigDecimal value,
                                              boolean enabled, LocalDateTime now) {
        auth.checkAdmin(adminId);
        if (value == null || value.signum() <= 0) {
            throw new IllegalArgumentException("The limit must be greater than zero.");
        }
        AnomalyRuleSetting previous = activeSetting(ruleName, now)
                .orElseThrow(() -> new IllegalArgumentException("Unknown rule: " + ruleName));

        AnomalyRuleSetting next = new AnomalyRuleSetting();
        next.setRuleName(ruleName);
        next.setThresholdValue(value.setScale(2, java.math.RoundingMode.HALF_UP));
        next.setEnabled(enabled);
        next.setEffectiveFrom(now);
        next.setDescription(previous.getDescription());
        return settings.save(next);
    }
}