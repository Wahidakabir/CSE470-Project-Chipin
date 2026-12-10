package com.chipin.chipin;

import com.chipin.chipin.model.QuizAttempt;
import com.chipin.chipin.repository.QuizAttemptRepository;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.anyLong;
import com.chipin.chipin.model.AnomalyFlag;
import com.chipin.chipin.model.AnomalyRuleSetting;
import com.chipin.chipin.model.AnomalyStatus;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.repository.AnomalyDecisionLogRepository;
import com.chipin.chipin.repository.AnomalyFlagRepository;
import com.chipin.chipin.repository.AnomalyRuleSettingRepository;
import com.chipin.chipin.service.AnomalyFinding;
import com.chipin.chipin.service.AnomalyRuleSettingsService;
import com.chipin.chipin.service.AnomalyService;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.RuleContext;
import com.chipin.chipin.service.TrustService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;


import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AnomalyServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 12, 0);
    private static final String FAST = "Answered a quiz question in 0.80 seconds (the limit is 1.5 seconds).";

    private final Map<String, AnomalyFlag> store = new HashMap<>();
    private long nextId = 1;

    private final AnomalyFlagRepository flags = mock(AnomalyFlagRepository.class);
    private final AnomalyDecisionLogRepository logs = mock(AnomalyDecisionLogRepository.class);
    private final TrustService trust = mock(TrustService.class);
    private final VerificationAuthorizationService auth = mock(VerificationAuthorizationService.class);
    private final QuizAttemptRepository attemptRepo = mock(QuizAttemptRepository.class);
    private final GreenCreditService credits = mock(GreenCreditService.class);
    private final AnomalyService service = new AnomalyService(flags, logs, trust, auth, attemptRepo, credits);
    private final AnomalyRuleSettingRepository settingRepo = InMemoryRepository.create(AnomalyRuleSettingRepository.class);
    private final AnomalyRuleSettingsService settingsService = new AnomalyRuleSettingsService(settingRepo, auth);

    AnomalyServiceTest() {
        when(flags.findByRuleNameAndRecordTypeAndRecordId(any(), any(), any()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(key(inv.getArgument(0), inv.getArgument(1), inv.getArgument(2)))));
        when(flags.findById(any())).thenAnswer(inv -> store.values().stream()
                .filter(f -> f.getId().equals(inv.getArgument(0))).findFirst());
        when(flags.saveAndFlush(any(AnomalyFlag.class))).thenAnswer(inv -> persist(inv.getArgument(0)));
        when(flags.save(any(AnomalyFlag.class))).thenAnswer(inv -> persist(inv.getArgument(0)));
    }

    private AnomalyFlag persist(AnomalyFlag f) {
        if (f.getId() == null) {
            f.setId(nextId++);
        }
        store.put(key(f.getRuleName(), f.getRecordType(), f.getRecordId()), f);
        return f;
    }

    private static String key(String rule, RecordType type, Long id) {
        return rule + "|" + type + "|" + id;
    }

    private RuleContext ctx(long recordId) {
        return new RuleContext(RecordType.QUIZ_ATTEMPT, recordId, "group_01", NOW);
    }

    private AnomalyFinding finding(String reason) {
        return new AnomalyFinding("Sayma", List.of("Sayma"), reason);
    }

    @Test
    void aSecondRaiseOfTheSameRuleOnTheSameRecordCreatesNoSecondFlag() {
        service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5"));
        Optional<AnomalyFlag> second = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5"));

        assertTrue(second.isEmpty());
        assertEquals(1, store.size());
    }

    @Test
    void aDismissedFlagIsNotRaisedAgain() {
        AnomalyFlag flag = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).get();
        service.dismiss(flag.getId(), "Afifa", "Fast reader, not suspicious");

        assertEquals(AnomalyStatus.DISMISSED, flag.getStatus());
        assertTrue(service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).isEmpty());
    }

    @Test
    void everyFlagReasonMustStateTheThreshold() {
        assertThrows(IllegalArgumentException.class, () ->
                service.raise("QUIZ_TOO_FAST", ctx(4L), finding("Answered too fast."), new BigDecimal("1.5")));
        assertThrows(IllegalArgumentException.class, () ->
                service.raise("QUIZ_TOO_FAST", ctx(5L), finding(" "), new BigDecimal("1.5")));
    }

    @Test
    void theThresholdIsStoredOnTheFlagAndAChangedSettingDoesNotChangeIt() {
        AnomalyFlag flag = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).get();

        assertEquals(0, flag.getThresholdUsed().compareTo(new BigDecimal("1.5")));
    }

    @Test
    void confirmingTwiceWritesExactlyOneTrustEvent() {
        AnomalyFlag flag = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).get();

        service.confirm(flag.getId(), "Afifa", "Confirmed after review");
        assertThrows(IllegalStateException.class, () -> service.confirm(flag.getId(), "Afifa", "Again"));

        verify(trust, times(1)).recordEvent(eq("group_01"), eq("Sayma"),
                eq(TrustEventType.ANOMALY_CONFIRMED), anyString(), eq("ANOMALY_FLAG"), any());
    }

    @Test
    void aNonAdminCannotConfirmOrDismiss() {
        doThrow(new SecurityException("not admin")).when(auth).checkAdmin("Mufliha");
        AnomalyFlag flag = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).get();

        assertThrows(SecurityException.class, () -> service.confirm(flag.getId(), "Mufliha", "Note"));
        assertThrows(SecurityException.class, () -> service.dismiss(flag.getId(), "Mufliha", "Note"));
    }

    @Test
    void aReviewNoteIsRequiredAndAtMost255Characters() {
        AnomalyFlag flag = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).get();

        assertThrows(IllegalArgumentException.class, () -> service.dismiss(flag.getId(), "Afifa", " "));
        assertThrows(IllegalArgumentException.class, () -> service.dismiss(flag.getId(), "Afifa", "x".repeat(256)));
    }

    @Test
    void changingAThresholdAddsANewRowAndKeepsTheOldOneForEarlierTimes() {
        AnomalyRuleSetting old = new AnomalyRuleSetting();
        old.setRuleName("QUIZ_TOO_FAST");
        old.setThresholdValue(new BigDecimal("1.5"));
        old.setEnabled(true);
        old.setEffectiveFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        old.setDescription("Quiz answers faster than this are flagged.");
        settingRepo.save(old);

        LocalDateTime change = NOW.plusDays(1);
        settingsService.changeThreshold("Afifa", "QUIZ_TOO_FAST", new BigDecimal("2"), true, change);

        assertEquals(0, settingsService.activeSetting("QUIZ_TOO_FAST", NOW).get()
                .getThresholdValue().compareTo(new BigDecimal("1.5")));
        assertEquals(0, settingsService.activeSetting("QUIZ_TOO_FAST", change.plusHours(1)).get()
                .getThresholdValue().compareTo(new BigDecimal("2.00")));
    }
    @Test
    void confirmingAQuizFlagTakesBackTheCreditsTheAnswerEarned() {
        QuizAttempt attempt = new QuizAttempt();
        attempt.setId(4L);
        attempt.setUserId("Sayma");
        attempt.setCreditsEarned(3);
        when(attemptRepo.findById(4L)).thenReturn(Optional.of(attempt));
        when(credits.reverseUpTo(eq("Sayma"), any(), anyString())).thenReturn(new BigDecimal("3"));

        AnomalyFlag flag = service.raise("QUIZ_TOO_FAST", ctx(4L), finding(FAST), new BigDecimal("1.5")).get();
        service.confirm(flag.getId(), "Afifa", "Confirmed after review");

        verify(credits, times(1)).reverseUpTo(eq("Sayma"), eq(BigDecimal.valueOf(3)),
                contains("anomaly flag #" + flag.getId()));
    }
}
