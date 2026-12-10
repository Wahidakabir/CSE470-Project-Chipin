package com.chipin.chipin;

import com.chipin.chipin.model.AnomalyRuleSetting;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.service.AnomalyEngine;
import com.chipin.chipin.service.AnomalyFinding;
import com.chipin.chipin.service.AnomalyRule;
import com.chipin.chipin.service.AnomalyRuleSettingsService;
import com.chipin.chipin.service.AnomalyService;
import com.chipin.chipin.service.RuleContext;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AnomalyEngineTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 12, 0);

    private final AnomalyRuleSettingsService settings = mock(AnomalyRuleSettingsService.class);
    private final AnomalyService anomalies = mock(AnomalyService.class);
    private final RuleContext ctx = new RuleContext(RecordType.QUIZ_ATTEMPT, 5L, "group_01", NOW);

    private AnomalyRuleSetting setting(boolean enabled) {
        AnomalyRuleSetting s = new AnomalyRuleSetting();
        s.setRuleName("X");
        s.setThresholdValue(new BigDecimal("1.5"));
        s.setEnabled(enabled);
        s.setEffectiveFrom(NOW.minusDays(1));
        return s;
    }

    // A test rule: can throw, can fire, and counts how many times it was evaluated.
    private static class FakeRule implements AnomalyRule {
        final String name;
        final boolean fails;
        final boolean fires;
        int calls;

        FakeRule(String name, boolean fails, boolean fires) {
            this.name = name;
            this.fails = fails;
            this.fires = fires;
        }

        @Override public String ruleName() { return name; }
        @Override public RecordType recordType() { return RecordType.QUIZ_ATTEMPT; }

        @Override
        public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
            calls++;
            if (fails) {
                throw new IllegalStateException("broken rule");
            }
            return fires
                    ? Optional.of(new AnomalyFinding("Afifa", List.of("Afifa"),
                            "Answered in 0.80 seconds (the limit is 1.5 seconds)."))
                    : Optional.empty();
        }
    }

    @Test
    void aFailingRuleDoesNotStopTheOtherRules() {
        FakeRule broken = new FakeRule("BROKEN", true, false);
        FakeRule working = new FakeRule("OK", false, true);
        AnomalyEngine engine = new AnomalyEngine(List.of(broken, working), settings, anomalies);
        when(settings.activeSetting(anyString(), any())).thenReturn(Optional.of(setting(true)));
        when(anomalies.raise(anyString(), any(), any(), any())).thenReturn(Optional.empty());

        engine.runFor(ctx);

        assertEquals(1, working.calls);
        verify(anomalies).raise(eq("OK"), any(), any(), any());
    }

    @Test
    void aDisabledRuleIsSkipped() {
        FakeRule rule = new FakeRule("OK", false, true);
        AnomalyEngine engine = new AnomalyEngine(List.of(rule), settings, anomalies);
        when(settings.activeSetting(anyString(), any())).thenReturn(Optional.of(setting(false)));

        engine.runFor(ctx);

        assertEquals(0, rule.calls);
        verify(anomalies, never()).raise(any(), any(), any(), any());
    }

    @Test
    void anAlreadyFlaggedRecordIsNotTreatedAsAnError() {
        FakeRule rule = new FakeRule("OK", false, true);
        AnomalyEngine engine = new AnomalyEngine(List.of(rule), settings, anomalies);
        when(settings.activeSetting(anyString(), any())).thenReturn(Optional.of(setting(true)));
        when(anomalies.raise(anyString(), any(), any(), any()))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertDoesNotThrow(() -> engine.runFor(ctx));
    }
}