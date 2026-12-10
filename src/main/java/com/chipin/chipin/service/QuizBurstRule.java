package com.chipin.chipin.service;

import com.chipin.chipin.model.QuizAttempt;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.QuizAttemptRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

// More quiz sessions started in one hour than the limit. Flags only the first attempt of
// the session that crosses the limit, so one burst gives one flag.
@Component
public class QuizBurstRule implements AnomalyRule {

    public static final String NAME = "QUIZ_BURST";
    private static final int WINDOW_HOURS = 1;

    private final QuizAttemptRepository attempts;

    public QuizBurstRule(QuizAttemptRepository attempts) {
        this.attempts = attempts;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.QUIZ_ATTEMPT; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<QuizAttempt> found = attempts.findById(context.recordId());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        QuizAttempt a = found.get();

        LocalDateTime since = context.now().minusHours(WINDOW_HOURS);
        Set<Integer> sessionsInWindow = new HashSet<>();
        Long firstAttemptOfThisSession = null;
        for (QuizAttempt o : attempts.findByUserId(a.getUserId())) {
            if (o.getAssignedAt() != null && !o.getAssignedAt().isBefore(since)) {
                sessionsInWindow.add(o.getSessionNo());
            }
            if (o.getSessionNo() == a.getSessionNo()
                    && (firstAttemptOfThisSession == null || o.getId() < firstAttemptOfThisSession)) {
                firstAttemptOfThisSession = o.getId();
            }
        }

        boolean isFirstOfSession = a.getId().equals(firstAttemptOfThisSession);
        if (sessionsInWindow.size() <= threshold.intValue() || !isFirstOfSession) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Started %d quiz sessions within the last hour (the limit is %s per hour).",
                sessionsInWindow.size(), AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(a.getUserId(), List.of(a.getUserId()), reason));
    }
}