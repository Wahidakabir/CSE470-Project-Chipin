package com.chipin.chipin.service;

import com.chipin.chipin.model.AnomalyDecisionLog;
import com.chipin.chipin.model.AnomalyFlag;
import com.chipin.chipin.model.AnomalyStatus;
import com.chipin.chipin.model.QuizAttempt;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.repository.AnomalyDecisionLogRepository;
import com.chipin.chipin.repository.AnomalyFlagRepository;
import com.chipin.chipin.repository.QuizAttemptRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Feature 18: raises flags and records the admin's decisions.
 * Nothing is deleted. Confirming a flag writes one trust event and, for quiz answers,
 * takes back the credits that answer earned. Both are recorded in the ledger and the decision log.
 */
@Service
public class AnomalyService {

    private final AnomalyFlagRepository flags;
    private final AnomalyDecisionLogRepository logs;
    private final TrustService trustService;
    private final VerificationAuthorizationService auth;
    private final QuizAttemptRepository attempts;
    private final GreenCreditService credits;

    public AnomalyService(AnomalyFlagRepository flags, AnomalyDecisionLogRepository logs,
                          TrustService trustService, VerificationAuthorizationService auth,
                          QuizAttemptRepository attempts, GreenCreditService credits) {
        this.flags = flags;
        this.logs = logs;
        this.trustService = trustService;
        this.auth = auth;
        this.attempts = attempts;
        this.credits = credits;
    }

    // Own transaction, so a failed insert cannot undo the user's action. A duplicate key
    // surfaces as DataIntegrityViolationException, which the engine logs as "already flagged".
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<AnomalyFlag> raise(String ruleName, RuleContext context,
                                       AnomalyFinding finding, BigDecimal threshold) {
        if (finding == null || finding.reason() == null || finding.reason().isBlank()) {
            throw new IllegalArgumentException("Every flag needs a plain-language reason.");
        }
        if (!finding.reason().contains(AnomalyRule.number(threshold))) {
            throw new IllegalArgumentException("The reason must state the limit that was used.");
        }
        // Covers flags that are open AND flags that were dismissed earlier: neither is raised again.
        if (flags.findByRuleNameAndRecordTypeAndRecordId(ruleName, context.recordType(), context.recordId()).isPresent()) {
            return Optional.empty();
        }

        AnomalyFlag flag = new AnomalyFlag();
        flag.setRuleName(ruleName);
        flag.setRecordType(context.recordType());
        flag.setRecordId(context.recordId());
        flag.setGroupId(context.groupId());
        flag.setSubjectUserId(finding.subjectUserId());
        flag.setUserIds(String.join(",", finding.involvedUserIds()));
        flag.setReason(truncate(finding.reason(), 255));
        flag.setThresholdUsed(threshold);
        flag.setStatus(AnomalyStatus.OPEN);
        flag.setCreatedAt(context.now());

        AnomalyFlag saved = flags.saveAndFlush(flag);
        logs.save(entry(saved.getId(), "RAISED", "system", saved.getReason()));
        return Optional.of(saved);
    }

    // Confirming records the decision, writes one trust event, and reverses the credits
    // of a flagged quiz answer. Nothing happens automatically before an admin confirms.
    @Transactional
    public AnomalyFlag confirm(Long flagId, String adminId, String note) {
        auth.checkAdmin(adminId);
        String cleanNote = requireNote(note);
        AnomalyFlag flag = requireOpen(flagId);
        decide(flag, AnomalyStatus.CONFIRMED, adminId, cleanNote, "CONFIRMED");
        trustService.recordEvent(flag.getGroupId(), flag.getSubjectUserId(), TrustEventType.ANOMALY_CONFIRMED,
                "Admin confirmed flag #" + flag.getId() + " (" + flag.getRuleName() + ").",
                "ANOMALY_FLAG", flag.getId());
        reverseQuizCredits(flag, adminId);
        return flag;
    }

    @Transactional
    public AnomalyFlag dismiss(Long flagId, String adminId, String note) {
        auth.checkAdmin(adminId);
        String cleanNote = requireNote(note);
        AnomalyFlag flag = requireOpen(flagId);
        decide(flag, AnomalyStatus.DISMISSED, adminId, cleanNote, "DISMISSED");
        return flag;
    }

    @Transactional(readOnly = true)
    public List<AnomalyFlag> openFlags() {
        return flags.findByStatusOrderByCreatedAtDesc(AnomalyStatus.OPEN);
    }

    // How many flags each rule raised that an admin dismissed. High numbers suggest a threshold is too strict.
    @Transactional(readOnly = true)
    public Map<String, Long> dismissedCountsByRule() {
        Map<String, Long> counts = new TreeMap<>();
        for (AnomalyFlag f : flags.findByStatus(AnomalyStatus.DISMISSED)) {
            counts.merge(f.getRuleName(), 1L, Long::sum);
        }
        return counts;
    }

    public boolean isAdmin(String userId) {
        return auth.isAdmin(userId);
    }

    // ---------- Helpers ----------

    // Takes back the credits a flagged quiz answer earned. The original credit row stays in the
    // ledger; the reversal is a new negative row that names the flag. Only what the member still
    // holds can be taken back, and any shortfall is written to the decision log.
    private void reverseQuizCredits(AnomalyFlag flag, String adminId) {
        if (flag.getRecordType() != RecordType.QUIZ_ATTEMPT) {
            return;
        }
        Optional<QuizAttempt> found = attempts.findById(flag.getRecordId());
        if (found.isEmpty() || found.get().getCreditsEarned() <= 0) {
            return;
        }
        QuizAttempt attempt = found.get();
        BigDecimal earned = BigDecimal.valueOf(attempt.getCreditsEarned());
        String reason = "Reversed for quiz answer #" + attempt.getId()
                + " (anomaly flag #" + flag.getId() + ", confirmed by " + adminId.trim() + ").";

        BigDecimal taken = credits.reverseUpTo(attempt.getUserId(), earned, reason);
        String summary = "Took back " + taken.stripTrailingZeros().toPlainString()
                + " of " + earned.stripTrailingZeros().toPlainString() + " credits"
                + (taken.compareTo(earned) < 0 ? " (the rest had already been spent)." : ".");
        logs.save(entry(flag.getId(), "CREDITS_REVERSED", adminId.trim(), summary));
    }

    private void decide(AnomalyFlag flag, AnomalyStatus status, String adminId, String note, String action) {
        flag.setStatus(status);
        flag.setReviewedBy(adminId.trim());
        flag.setReviewNote(note);
        flag.setDecidedAt(LocalDateTime.now());
        flags.save(flag);
        logs.save(entry(flag.getId(), action, adminId.trim(), note));
    }

    private AnomalyFlag requireOpen(Long flagId) {
        AnomalyFlag flag = flags.findById(flagId)
                .orElseThrow(() -> new IllegalArgumentException("Flag not found: #" + flagId));
        if (flag.getStatus() != AnomalyStatus.OPEN) {
            throw new IllegalStateException("This flag was already "
                    + flag.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        return flag;
    }

    private String requireNote(String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("A review note is required.");
        }
        if (note.trim().length() > 255) {
            throw new IllegalArgumentException("The review note cannot exceed 255 characters.");
        }
        return note.trim();
    }

    private AnomalyDecisionLog entry(Long flagId, String action, String actor, String note) {
        AnomalyDecisionLog e = new AnomalyDecisionLog();
        e.setFlagId(flagId);
        e.setAction(action);
        e.setActorId(actor);
        e.setNote(truncate(note, 255));
        e.setCreatedAt(LocalDateTime.now());
        return e;
    }

    private String truncate(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}