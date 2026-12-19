package com.chipin.chipin.service;

import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.ExpenseProposal;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.PlantingBatch;
import com.chipin.chipin.model.QuizAttempt;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.repository.ExpenseProposalRepository;
import com.chipin.chipin.repository.ExpenseRepository;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import com.chipin.chipin.repository.PlantingBatchRepository;
import com.chipin.chipin.repository.QuizAttemptRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Runs every rule over records created in the last few days. Running it twice is safe:
 * the unique key on flags stops duplicates, and dismissed flags are never raised again.
 */
@Service
public class AnomalyScanService {

    private static final String GROUP_ID = "group_01";

    private final QuizAttemptRepository attempts;
    private final CreditTransactionRepository credits;
    private final PaymentVerificationRepository verifications;
    private final ExpenseRepository expenses;
    private final ExpenseProposalRepository proposals;
    private final PlantingBatchRepository plantingBatches;
    private final AnomalyEngine engine;
    private final int windowDays;

    public AnomalyScanService(QuizAttemptRepository attempts, CreditTransactionRepository credits,
                              PaymentVerificationRepository verifications, ExpenseRepository expenses,
                              ExpenseProposalRepository proposals, PlantingBatchRepository plantingBatches,
                              AnomalyEngine engine,
                              @Value("${chipin.anomaly.window-days:2}") int windowDays) {
        this.attempts = attempts;
        this.credits = credits;
        this.verifications = verifications;
        this.expenses = expenses;
        this.proposals = proposals;
        this.plantingBatches = plantingBatches;
        this.engine = engine;
        this.windowDays = windowDays;
    }

    // Read-only transaction, so lazily loaded bill splits are available to the rules.
    @Transactional(readOnly = true)
    public int scan(LocalDateTime now) {
        LocalDateTime since = now.minusDays(windowDays);
        int checked = 0;
        for (QuizAttempt a : attempts.findAll()) {
            if (recent(a.getAssignedAt(), since)) { check(RecordType.QUIZ_ATTEMPT, a.getId(), now); checked++; }
        }
        for (CreditTransaction t : credits.findAll()) {
            if (recent(t.getCreatedAt(), since)) { check(RecordType.CREDIT_TRANSACTION, t.getId(), now); checked++; }
        }
        for (PaymentVerification v : verifications.findAll()) {
            if (recent(v.getCreatedAt(), since)) { check(RecordType.PAYMENT_VERIFICATION, v.getId(), now); checked++; }
        }
        for (Expense e : expenses.findAll()) {
            if (recent(e.getCreatedAt(), since)) { check(RecordType.EXPENSE, e.getId(), now); checked++; }
        }
        for (ExpenseProposal p : proposals.findAll()) {
            if (recent(p.getCreatedAt(), since)) { check(RecordType.PROPOSAL, p.getId(), now); checked++; }
        }
        for (PlantingBatch b : plantingBatches.findAll()) {
            if (recent(b.getPlantedAt(), since)) { check(RecordType.PLANTING_BATCH, b.getId(), now); checked++; }
        }
        return checked;
    }

    private void check(RecordType type, Long id, LocalDateTime now) {
        engine.runFor(new RuleContext(type, id, GROUP_ID, now));
    }

    private static boolean recent(LocalDateTime time, LocalDateTime since) {
        return time != null && !time.isBefore(since);
    }
}