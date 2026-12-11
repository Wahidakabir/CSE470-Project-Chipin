package com.chipin.chipin.service;

import com.chipin.chipin.model.Conversion;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.ConversionRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Feature 18 rule for conversions: a member converts more often in one day than the limit.
@Component
public class ConversionCountRule implements AnomalyRule {

    public static final String NAME = "CONVERSIONS_PER_DAY";

    private final ConversionRepository conversions;

    public ConversionCountRule(ConversionRepository conversions) {
        this.conversions = conversions;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.CONVERSION; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<Conversion> found = conversions.findById(context.recordId());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Conversion c = found.get();
        long today = conversions.findByUserIdOrderByIdDesc(c.getUserId()).stream()
                .filter(o -> o.getConvertedAt().toLocalDate().equals(c.getConvertedAt().toLocalDate()))
                .count();
        if (today <= threshold.longValue()) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Converted green credits %d times today (the limit is %s conversions per day).",
                today, AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(c.getUserId(), List.of(c.getUserId()), reason));
    }
}