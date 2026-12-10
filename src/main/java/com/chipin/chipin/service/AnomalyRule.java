package com.chipin.chipin.service;

import com.chipin.chipin.model.RecordType;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * One check. Each rule is its own @Component class, so a new rule is added by adding a class.
 * The engine reads the threshold from the database and passes it in, and the rule uses that
 * same value in its reason.
 */
public interface AnomalyRule {

    String ruleName();

    RecordType recordType();

    Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold);

    // Writes a number for a plain-language reason: 1.50 becomes "1.5", 30.00 becomes "30".
    static String number(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }
}