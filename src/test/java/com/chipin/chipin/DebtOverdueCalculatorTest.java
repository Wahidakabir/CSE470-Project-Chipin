package com.chipin.chipin;

import com.chipin.chipin.model.DebtReminderType;
import com.chipin.chipin.model.OverdueStatus;
import com.chipin.chipin.model.ReminderTargetType;
import com.chipin.chipin.service.DebtOverdueCalculator;
import com.chipin.chipin.service.DebtOverdueCalculator.ReminderCandidate;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DebtOverdueCalculatorTest {

    @Test
    void evaluateStatus_coversUpcomingDueSoonDueTodayOverdueAndSettled() {
        LocalDate dueDate = LocalDate.of(2026, 6, 15);
        BigDecimal balance = new BigDecimal("1200.00");

        assertEquals(OverdueStatus.UPCOMING,
                DebtOverdueCalculator.evaluateStatus(balance, dueDate, LocalDate.of(2026, 6, 10), 3));
        assertEquals(OverdueStatus.DUE_SOON,
                DebtOverdueCalculator.evaluateStatus(balance, dueDate, LocalDate.of(2026, 6, 12), 3));
        assertEquals(OverdueStatus.DUE_TODAY,
                DebtOverdueCalculator.evaluateStatus(balance, dueDate, LocalDate.of(2026, 6, 15), 3));
        assertEquals(OverdueStatus.OVERDUE,
                DebtOverdueCalculator.evaluateStatus(balance, dueDate, LocalDate.of(2026, 6, 16), 3));
        assertEquals(OverdueStatus.SETTLED,
                DebtOverdueCalculator.evaluateStatus(BigDecimal.ZERO, dueDate, LocalDate.of(2026, 6, 20), 3));
    }

    @Test
    void calculateDaysOverdue_zeroWhenSettledOrNotPastDue() {
        LocalDate dueDate = LocalDate.of(2026, 6, 15);

        assertEquals(0L, DebtOverdueCalculator.calculateDaysOverdue(new BigDecimal("500.00"), dueDate, dueDate));
        assertEquals(0L, DebtOverdueCalculator.calculateDaysOverdue(new BigDecimal("500.00"), dueDate, dueDate.minusDays(2)));
        assertEquals(4L, DebtOverdueCalculator.calculateDaysOverdue(new BigDecimal("500.00"), dueDate, dueDate.plusDays(4)));
        assertEquals(0L, DebtOverdueCalculator.calculateDaysOverdue(BigDecimal.ZERO, dueDate, dueDate.plusDays(4)));
    }

    @Test
    void evaluateCandidates_producesPreDeadlineInitialAndFollowupDeterministically() {
        LocalDate dueDate = LocalDate.of(2026, 6, 15);
        BigDecimal remaining = new BigDecimal("800.00");

        List<ReminderCandidate> pre = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.minusDays(2), 3, 3);
        assertEquals(1, pre.size());
        assertEquals(DebtReminderType.PRE_DEADLINE, pre.get(0).type());
        assertEquals("DEBT_PAIR:10:DUE:2026-06-15:PRE_DEADLINE", pre.get(0).idempotencyKey());

        List<ReminderCandidate> dueToday = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate, 3, 3);
        assertTrue(dueToday.isEmpty());

        List<ReminderCandidate> dayOneOverdue = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.plusDays(1), 3, 3);
        assertEquals(1, dayOneOverdue.size());
        assertEquals(DebtReminderType.OVERDUE_INITIAL, dayOneOverdue.get(0).type());
        assertEquals("DEBT_PAIR:10:DUE:2026-06-15:OVERDUE_INITIAL", dayOneOverdue.get(0).idempotencyKey());

        List<ReminderCandidate> daySixOverdue = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.plusDays(6), 3, 3);
        assertEquals(2, daySixOverdue.size());
        assertEquals(DebtReminderType.OVERDUE_INITIAL, daySixOverdue.get(0).type());
        assertEquals(DebtReminderType.OVERDUE_FOLLOWUP, daySixOverdue.get(1).type());
        assertEquals("DEBT_PAIR:10:DUE:2026-06-15:OVERDUE_FOLLOWUP:1", daySixOverdue.get(1).idempotencyKey());

        List<ReminderCandidate> daySevenOverdue = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.plusDays(7), 3, 3);
        assertEquals(2, daySevenOverdue.size());
        assertEquals("DEBT_PAIR:10:DUE:2026-06-15:OVERDUE_FOLLOWUP:2", daySevenOverdue.get(1).idempotencyKey());

        List<ReminderCandidate> settled = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, BigDecimal.ZERO, dueDate, dueDate.plusDays(6), 3, 3);
        assertTrue(settled.isEmpty());
    }

    @Test
    void filterEligibleForDate_suppressesSameDayFollowupAndRespectsRepeatInterval() {
        LocalDate dueDate = LocalDate.of(2026, 6, 15);
        BigDecimal remaining = new BigDecimal("800.00");

        List<ReminderCandidate> dayFour = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.plusDays(4), 3, 3);
        assertEquals(2, dayFour.size());

        // Same-day check after initial overdue reminder emitted on dueDate+4 -> all overdue candidates suppressed
        List<ReminderCandidate> sameDayAfterInitial = DebtOverdueCalculator.filterEligibleForDate(
                dayFour, dueDate.plusDays(4), dueDate.plusDays(4), 3);
        assertTrue(sameDayAfterInitial.isEmpty());

        // Next day (only 1 day elapsed < repeatDays=3) -> OVERDUE_FOLLOWUP still suppressed
        List<ReminderCandidate> dayFive = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.plusDays(5), 3, 3);
        List<ReminderCandidate> filteredDayFive = DebtOverdueCalculator.filterEligibleForDate(
                dayFive, dueDate.plusDays(4), dueDate.plusDays(5), 3);
        assertEquals(1, filteredDayFive.size());
        assertEquals(DebtReminderType.OVERDUE_INITIAL, filteredDayFive.get(0).type());

        // 3 days later (dueDate + 7) -> repeat interval elapsed, follow-up eligible
        List<ReminderCandidate> daySeven = DebtOverdueCalculator.evaluateCandidates(
                ReminderTargetType.DEBT_PAIR, 10L, remaining, dueDate, dueDate.plusDays(7), 3, 3);
        List<ReminderCandidate> filteredDaySeven = DebtOverdueCalculator.filterEligibleForDate(
                daySeven, dueDate.plusDays(4), dueDate.plusDays(7), 3);
        assertEquals(2, filteredDaySeven.size());
        assertEquals(DebtReminderType.OVERDUE_FOLLOWUP, filteredDaySeven.get(1).type());
    }
}
