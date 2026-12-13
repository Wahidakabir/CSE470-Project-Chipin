package com.chipin.chipin.service;

import com.chipin.chipin.model.DebtReminderType;
import com.chipin.chipin.model.OverdueStatus;
import com.chipin.chipin.model.ReminderTargetType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure date and monetary evaluation helpers for Feature 14 (Smart Debt Reminder & Overdue Management).
 */
public final class DebtOverdueCalculator {

    private DebtOverdueCalculator() {}

    public record ReminderCandidate(DebtReminderType type, String idempotencyKey, long daysOverdue) {}

    public static OverdueStatus evaluateStatus(BigDecimal remainingAmount,
                                               LocalDate dueDate,
                                               LocalDate today,
                                               int preDeadlineDays) {
        if (remainingAmount == null || remainingAmount.signum() <= 0) {
            return OverdueStatus.SETTLED;
        }
        Objects.requireNonNull(dueDate, "Due date is required");
        Objects.requireNonNull(today, "Reference date is required");
        int effectivePreDays = Math.max(1, preDeadlineDays);

        if (today.isAfter(dueDate)) {
            return OverdueStatus.OVERDUE;
        }
        if (today.isEqual(dueDate)) {
            return OverdueStatus.DUE_TODAY;
        }
        long daysUntilDue = ChronoUnit.DAYS.between(today, dueDate);
        if (daysUntilDue <= effectivePreDays) {
            return OverdueStatus.DUE_SOON;
        }
        return OverdueStatus.UPCOMING;
    }

    public static long calculateDaysOverdue(BigDecimal remainingAmount, LocalDate dueDate, LocalDate today) {
        if (remainingAmount == null || remainingAmount.signum() <= 0 || dueDate == null || today == null) {
            return 0L;
        }
        if (!today.isAfter(dueDate)) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(dueDate, today);
    }

    public static long calculateDaysUntilDue(LocalDate dueDate, LocalDate today) {
        if (dueDate == null || today == null || today.isAfter(dueDate)) {
            return 0L;
        }
        return ChronoUnit.DAYS.between(today, dueDate);
    }

    /**
     * Determines ordered reminder candidates eligible for today's check.
     * Callers select the first candidate whose idempotencyKey does not yet exist,
     * ensuring at most one reminder per target per cycle check and strict idempotency.
     */
    public static List<ReminderCandidate> evaluateCandidates(ReminderTargetType targetType,
                                                             Long targetId,
                                                             BigDecimal remainingAmount,
                                                             LocalDate dueDate,
                                                             LocalDate today,
                                                             int preDeadlineDays,
                                                             int overdueRepeatDays) {
        if (targetType == null || targetId == null || remainingAmount == null || remainingAmount.signum() <= 0
                || dueDate == null || today == null) {
            return List.of();
        }
        int effectivePreDays = Math.max(1, preDeadlineDays);
        int effectiveRepeatDays = Math.max(1, overdueRepeatDays);

        String baseKey = targetType.name() + ":" + targetId + ":DUE:" + dueDate;

        if (today.isBefore(dueDate)) {
            long daysUntil = ChronoUnit.DAYS.between(today, dueDate);
            if (daysUntil > 0 && daysUntil <= effectivePreDays) {
                return List.of(new ReminderCandidate(
                        DebtReminderType.PRE_DEADLINE,
                        baseKey + ":PRE_DEADLINE",
                        0L
                ));
            }
            return List.of();
        }

        if (today.isEqual(dueDate)) {
            return List.of();
        }

        long daysOverdue = ChronoUnit.DAYS.between(dueDate, today);
        List<ReminderCandidate> candidates = new ArrayList<>();
        candidates.add(new ReminderCandidate(
                DebtReminderType.OVERDUE_INITIAL,
                baseKey + ":OVERDUE_INITIAL",
                daysOverdue
        ));

        int cycle = (int) ((daysOverdue - 1) / effectiveRepeatDays);
        if (cycle >= 1) {
            candidates.add(new ReminderCandidate(
                    DebtReminderType.OVERDUE_FOLLOWUP,
                    baseKey + ":OVERDUE_FOLLOWUP:" + cycle,
                    daysOverdue
            ));
        }
        return candidates;
    }

    /**
     * Suppresses duplicate overdue reminders on the same calendar day (for example, when an initial
     * overdue reminder was sent on day >= 1 + repeatDays) and preserves the configured repeat interval
     * between consecutive overdue notifications.
     */
    public static List<ReminderCandidate> filterEligibleForDate(List<ReminderCandidate> candidates,
                                                              LocalDate lastOverdueSentDate,
                                                              LocalDate today,
                                                              int overdueRepeatDays) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        if (lastOverdueSentDate == null || today == null) {
            return candidates;
        }
        int effectiveRepeatDays = Math.max(1, overdueRepeatDays);
        long daysSinceLast = ChronoUnit.DAYS.between(lastOverdueSentDate, today);
        if (daysSinceLast <= 0) {
            return candidates.stream()
                    .filter(c -> c.type() == DebtReminderType.PRE_DEADLINE)
                    .toList();
        }
        if (daysSinceLast < effectiveRepeatDays) {
            return candidates.stream()
                    .filter(c -> c.type() != DebtReminderType.OVERDUE_FOLLOWUP)
                    .toList();
        }
        return candidates;
    }
}
