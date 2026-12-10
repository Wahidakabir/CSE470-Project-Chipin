package com.chipin.chipin;

import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.model.QuizAttempt;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.repository.QuizAttemptRepository;
import com.chipin.chipin.service.CreditCapRule;
import com.chipin.chipin.service.QuizBurstRule;
import com.chipin.chipin.service.QuizTooFastRule;
import com.chipin.chipin.service.RuleContext;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class AnomalyRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 12, 0);

    private final QuizAttemptRepository attempts = InMemoryRepository.create(QuizAttemptRepository.class);
    private final CreditTransactionRepository credits = InMemoryRepository.create(CreditTransactionRepository.class);
    private final QuizTooFastRule tooFast = new QuizTooFastRule(attempts);
    private final QuizBurstRule burst = new QuizBurstRule(attempts);
    private final CreditCapRule cap = new CreditCapRule(credits);

    private RuleContext ctx(RecordType type, Long id) {
        return new RuleContext(type, id, "group_01", NOW);
    }

    // answerSeconds < 0 means the question was started but not answered.
    private QuizAttempt attempt(String user, int session, LocalDateTime assigned, double answerSeconds) {
        QuizAttempt a = new QuizAttempt();
        a.setUserId(user);
        a.setQuestionId(1L);
        a.setSessionNo(session);
        a.setAssignedAt(assigned);
        a.setStartedAt(assigned);
        if (answerSeconds >= 0) {
            a.setAnsweredAt(assigned.plusNanos((long) (answerSeconds * 1_000_000_000L)));
        }
        return attempts.save(a);
    }

    private CreditTransaction award(String user, int amount, LocalDateTime when) {
        CreditTransaction t = new CreditTransaction();
        t.setUserId(user);
        t.setAmount(new BigDecimal(amount));
        t.setReason("QUIZ_CORRECT");
        t.setCreatedAt(when);
        return credits.save(t);
    }

    @Test
    void aFastAnswerIsFlaggedAndTheReasonStatesTheLimit() {
        QuizAttempt a = attempt("Afifa", 1, NOW, 0.8);

        var result = tooFast.evaluate(ctx(RecordType.QUIZ_ATTEMPT, a.getId()), new BigDecimal("1.5"));

        assertTrue(result.isPresent());
        assertTrue(result.get().reason().contains("(the limit is 1.5 seconds)"));
        assertFalse(result.get().reason().isBlank());
    }

    @Test
    void aSlowAnswerIsNotFlagged() {
        QuizAttempt a = attempt("Afifa", 1, NOW, 4.0);

        assertTrue(tooFast.evaluate(ctx(RecordType.QUIZ_ATTEMPT, a.getId()), new BigDecimal("1.5")).isEmpty());
    }

    @Test
    void burstFlagsOnlyTheFirstAttemptOfTheSessionThatCrossesTheLimit() {
        for (int s = 1; s <= 5; s++) {
            attempt("Afifa", s, NOW.minusMinutes(10), -1);
        }
        QuizAttempt first = attempt("Afifa", 6, NOW.minusMinutes(5), -1);
        QuizAttempt second = attempt("Afifa", 6, NOW.minusMinutes(5), -1);

        assertTrue(burst.evaluate(ctx(RecordType.QUIZ_ATTEMPT, first.getId()), new BigDecimal("5")).isPresent());
        assertTrue(burst.evaluate(ctx(RecordType.QUIZ_ATTEMPT, second.getId()), new BigDecimal("5")).isEmpty());
    }

    @Test
    void creditCapFlagsOnlyTheTransactionThatCrossesTheDailyLimit() {
        CreditTransaction t1 = award("Afifa", 20, NOW);
        CreditTransaction t2 = award("Afifa", 15, NOW);   // 35 today: crosses 30
        CreditTransaction t3 = award("Afifa", 5, NOW);    // already over: not flagged again

        assertTrue(cap.evaluate(ctx(RecordType.CREDIT_TRANSACTION, t1.getId()), new BigDecimal("30")).isEmpty());
        var crossing = cap.evaluate(ctx(RecordType.CREDIT_TRANSACTION, t2.getId()), new BigDecimal("30"));
        assertTrue(crossing.isPresent());
        assertTrue(crossing.get().reason().contains("daily limit of 30"));
        assertTrue(cap.evaluate(ctx(RecordType.CREDIT_TRANSACTION, t3.getId()), new BigDecimal("30")).isEmpty());
    }
}