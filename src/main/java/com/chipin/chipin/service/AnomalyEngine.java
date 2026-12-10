package com.chipin.chipin.service;

import com.chipin.chipin.model.AnomalyRuleSetting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Runs every rule for a saved record. Each rule is isolated: a failure is logged with the
 * rule name and the other rules still run. A duplicate flag is logged as "already flagged".
 */
@Service
public class AnomalyEngine {

    private static final Logger log = LoggerFactory.getLogger(AnomalyEngine.class);

    private final List<AnomalyRule> rules;
    private final AnomalyRuleSettingsService settings;
    private final AnomalyService anomalies;

    public AnomalyEngine(List<AnomalyRule> rules, AnomalyRuleSettingsService settings, AnomalyService anomalies) {
        this.rules = rules;
        this.settings = settings;
        this.anomalies = anomalies;
    }

    public void runFor(RuleContext context) {
        for (AnomalyRule rule : rules) {
            if (rule.recordType() != context.recordType()) {
                continue;
            }
            try {
                runOne(rule, context);
            } catch (DataIntegrityViolationException e) {
                log.info("Anomaly {} already flagged {} #{}", rule.ruleName(), context.recordType(), context.recordId());
            } catch (RuntimeException e) {
                log.error("Anomaly rule {} failed on {} #{}: {}", rule.ruleName(),
                        context.recordType(), context.recordId(), e.getMessage(), e);
            }
        }
    }

    private void runOne(AnomalyRule rule, RuleContext context) {
        Optional<AnomalyRuleSetting> setting = settings.activeSetting(rule.ruleName(), context.now());
        if (setting.isEmpty() || !setting.get().isEnabled()) {
            return;
        }
        BigDecimal threshold = setting.get().getThresholdValue();
        Optional<AnomalyFinding> finding = rule.evaluate(context, threshold);
        if (finding.isPresent()) {
            anomalies.raise(rule.ruleName(), context, finding.get(), threshold);
        }
    }
}