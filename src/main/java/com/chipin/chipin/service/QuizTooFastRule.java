package com.chipin.chipin.service;

import com.chipin.chipin.model.QuizAttempt;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.QuizAttemptRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// A quiz answer given faster than a person could read the question.
@Component
public class QuizTooFastRule implements AnomalyRule {

    public static final String NAME = "QUIZ_TOO_FAST";

    private final QuizAttemptRepository attempts;

    public QuizTooFastRule(QuizAttemptRepository attempts) {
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
        if (a.getStartedAt() == null || a.getAnsweredAt() == null) {
            return Optional.empty();
        }
        double seconds = Duration.between(a.getStartedAt(), a.getAnsweredAt()).toMillis() / 1000.0;
        if (seconds >= threshold.doubleValue()) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Answered a quiz question in %.2f seconds (the limit is %s seconds). "
                        + "A person usually needs longer to read a question.",
                seconds, AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(a.getUserId(), List.of(a.getUserId()), reason));
    }
}