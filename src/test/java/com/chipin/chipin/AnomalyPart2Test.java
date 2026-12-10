package com.chipin.chipin;

import com.chipin.chipin.model.AccountStatus;
import com.chipin.chipin.model.AnomalyFlag;
import com.chipin.chipin.model.AnomalyStatus;
import com.chipin.chipin.model.BanRequest;
import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.AnomalyFlagRepository;
import com.chipin.chipin.repository.BanRequestRepository;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.repository.ExpenseRepository;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import com.chipin.chipin.repository.QuizAttemptRepository;
import com.chipin.chipin.repository.QuizQuestionRepository;
import com.chipin.chipin.repository.UserStatusHistoryRepository;
import com.chipin.chipin.service.AccountStatusService;
import com.chipin.chipin.service.AnomalyEngine;
import com.chipin.chipin.service.EcoQuizService;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.LedgerIntegrityRule;
import com.chipin.chipin.service.ReusedProofRule;
import com.chipin.chipin.service.RuleContext;
import com.chipin.chipin.service.VerificationAuthorizationService;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class AnomalyPart2Test {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 8, 12, 0);
    private static final List<String> MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final UserStatusHistoryRepository history = InMemoryRepository.create(UserStatusHistoryRepository.class);
    private final BanRequestRepository bans = InMemoryRepository.create(BanRequestRepository.class);
    private final AnomalyFlagRepository flags = InMemoryRepository.create(AnomalyFlagRepository.class);
    private final VerificationAuthorizationService auth = mock(VerificationAuthorizationService.class);
    private final AccountStatusService accounts = new AccountStatusService(history, bans, flags, auth, MEMBERS);

    private RuleContext ctx(RecordType type, Long id) {
        return new RuleContext(type, id, "group_01", NOW);
    }

    private AnomalyFlag confirmedFlagAgainst(String member) {
        AnomalyFlag flag = new AnomalyFlag();
        flag.setRuleName("QUIZ_TOO_FAST");
        flag.setRecordType(RecordType.QUIZ_ATTEMPT);
        flag.setRecordId(1L);
        flag.setGroupId("group_01");
        flag.setSubjectUserId(member);
        flag.setReason("Answered a quiz question in 0.80 seconds (the limit is 1.5 seconds).");
        flag.setStatus(AnomalyStatus.CONFIRMED);
        return flags.save(flag);
    }

    @Test
    void reusedProofIsFlaggedOnItsSecondUploadNotItsFirst() {
        PaymentVerificationRepository repo = InMemoryRepository.create(PaymentVerificationRepository.class);
        ReusedProofRule rule = new ReusedProofRule(repo);

        PaymentVerification first = claim("same-file-hash");
        PaymentVerification savedFirst = repo.save(first);
        assertTrue(rule.evaluate(ctx(RecordType.PAYMENT_VERIFICATION, savedFirst.getId()), BigDecimal.ZERO).isEmpty());

        PaymentVerification savedSecond = repo.save(claim("same-file-hash"));
        var result = rule.evaluate(ctx(RecordType.PAYMENT_VERIFICATION, savedSecond.getId()), BigDecimal.ZERO);

        assertTrue(result.isPresent());
        assertTrue(result.get().reason().contains("the limit is 0"));
    }

    private PaymentVerification claim(String sha) {
        PaymentVerification pv = new PaymentVerification();
        pv.setGroupId("group_01");
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setAmount(new BigDecimal("200.00"));
        pv.setFileSha256(sha);
        return pv;
    }

    @Test
    void ledgerMismatchIsFlaggedButCentsOfRoundingAreAllowed() {
        ExpenseRepository expenses = InMemoryRepository.create(ExpenseRepository.class);
        LedgerIntegrityRule rule = new LedgerIntegrityRule(expenses);

        Expense off = expense(100.0, Map.of("Afifa", 40.0, "Sayma", 50.0));
        Expense roundedOk = expense(100.0, Map.of("Afifa", 40.0, "Sayma", 59.996));
        expenses.save(off);
        expenses.save(roundedOk);

        assertTrue(rule.evaluate(ctx(RecordType.EXPENSE, off.getId()), new BigDecimal("0.01")).isPresent());
        assertTrue(rule.evaluate(ctx(RecordType.EXPENSE, roundedOk.getId()), new BigDecimal("0.01")).isEmpty());
    }

    private Expense expense(double total, Map<String, Double> splits) {
        Expense e = new Expense();
        e.setGroupId("group_01");
        e.setPaidByUserId("Afifa");
        e.setTotalAmount(total);
        e.setSplits(splits);
        return e;
    }

    @Test
    void aSuspendedMemberCannotStartAQuizSession() {
        QuizQuestionRepository questions = InMemoryRepository.create(QuizQuestionRepository.class);
        GreenCreditService credits = new GreenCreditService(InMemoryRepository.create(CreditTransactionRepository.class));
        EcoQuizService quiz = new EcoQuizService(questions, InMemoryRepository.create(QuizAttemptRepository.class),
                credits, mock(AnomalyEngine.class), accounts);
        for (int i = 1; i <= 5; i++) {
            quiz.addQuestion("Question " + i + "?", List.of("A", "B"), 0, null, 2, 20);
        }

        accounts.suspend("Afifa", "Sayma", "Repeated fast answers under review");
        assertThrows(IllegalStateException.class, () -> quiz.startSession("Sayma", NOW));

        accounts.reinstate("Afifa", "Sayma", "Reviewed and cleared");
        assertDoesNotThrow(() -> quiz.startSession("Sayma", NOW));
    }

    @Test
    void theRequesterOfABanCannotApproveIt() {
        confirmedFlagAgainst("Sayma");
        AnomalyFlag flag = flags.findByStatus(AnomalyStatus.CONFIRMED).get(0);
        accounts.suspend("Afifa", "Sayma", "Repeated pattern");

        BanRequest request = accounts.requestBan("Afifa", "Sayma", flag.getId(), "Confirmed flag, repeated pattern");
        assertEquals("PENDING_BAN_APPROVAL", accounts.displayStatus("Sayma"));

        assertThrows(SecurityException.class, () -> accounts.approveBan("Afifa", request.getId(), "Approve"));
        assertEquals(AccountStatus.SUSPENDED, accounts.currentStatus("Sayma"));

        accounts.approveBan("Mufliha", request.getId(), "Second member agrees");
        assertEquals(AccountStatus.BANNED, accounts.currentStatus("Sayma"));
    }

    @Test
    void reinstatingKeepsTheOldHistoryRows() {
        accounts.suspend("Afifa", "Sayma", "Reason one");
        accounts.reinstate("Afifa", "Sayma", "Cleared");

        List<com.chipin.chipin.model.UserStatusHistory> rows = history.findByUserIdOrderByIdDesc("Sayma");
        assertEquals(2, rows.size());
        assertEquals(AccountStatus.ACTIVE, rows.get(0).getStatus());
        assertEquals(AccountStatus.SUSPENDED, rows.get(1).getStatus());
        assertEquals(AccountStatus.ACTIVE, accounts.currentStatus("Sayma"));
    }
}