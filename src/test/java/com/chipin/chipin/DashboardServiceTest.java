package com.chipin.chipin;

import com.chipin.chipin.dto.DashboardSummary;
import com.chipin.chipin.dto.FeatureLink;
import com.chipin.chipin.dto.FeatureSection;
import com.chipin.chipin.model.Expense;
import com.chipin.chipin.repository.*;
import com.chipin.chipin.service.DashboardService;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.RoundUpService;
import com.chipin.chipin.service.SettlementSchedulerService;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

// Dashboard tests. No database: repositories are in-memory stand-ins.
class DashboardServiceTest {

    private static final String GROUP = "group_01";
    private static final List<String> MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 18);

    private final ExpenseRepository expenses = InMemoryRepository.create(ExpenseRepository.class);
    private final DebtSimplificationService debts = new DebtSimplificationService(
            expenses, InMemoryRepository.create(DebtSettlementRepository.class),
            new RoundUpService(InMemoryRepository.create(RoundUpSettingsRepository.class),
                    InMemoryRepository.create(RoundUpSavingRepository.class)));
    private final SettlementSchedulerService scheduler = new SettlementSchedulerService(
            InMemoryRepository.create(SettlementScheduleRepository.class),
            InMemoryRepository.create(SettlementScheduleRunRepository.class),
            InMemoryRepository.create(SettlementReminderRepository.class), debts);
    private final DashboardService service = new DashboardService(debts, scheduler);

    private void owes(String payer, String debtor, double amount) {
        Map<String, Double> splits = new LinkedHashMap<>();
        splits.put(debtor, amount);
        Expense e = new Expense();
        e.setGroupId(GROUP);
        e.setPaidByUserId(payer);
        e.setCategory("Itemized Bill");
        e.setStatus("APPROVED");
        e.setSplits(splits);
        e.setCreatedAt(LocalDateTime.now());
        expenses.save(e);
    }

    @Test
    void listsEveryFeaturePageExactlyOnce() {
        Set<String> paths = new HashSet<>();
        Set<String> names = new HashSet<>();
        for (FeatureSection section : service.getSections()) {
            for (FeatureLink f : section.getFeatures()) {
                assertTrue(f.getPath().startsWith("/"));
                assertTrue(paths.add(f.getPath()), "duplicate path " + f.getPath());
                assertTrue(names.add(f.getName()), "duplicate name " + f.getName());
            }
        }
        assertEquals(15, service.getFeatureCount());
        assertEquals(15, paths.size());
    }

    @Test
    void myFeaturesAreAllLinked() {
        Set<String> paths = new HashSet<>();
        service.getSections().forEach(s -> s.getFeatures().forEach(f -> paths.add(f.getPath())));

        for (String mine : List.of("/debts", "/bills", "/roundup", "/settlement-scheduler", "/assets")) {
            assertTrue(paths.contains(mine), mine + " is missing");
        }
    }

    @Test
    void emptyGroupShowsSettledUpAndNoSchedule() {
        DashboardSummary summary = service.getSummary(GROUP, MEMBERS, TODAY);

        assertTrue(summary.isSettledUp());
        assertEquals(0, summary.getOpenReminders());
        assertEquals(0, summary.getActiveSchedules());
        assertNull(summary.getNextScheduledRun());
    }

    @Test
    void summaryShowsWhatIsOwedAndTheNextScheduledRun() {
        owes("Mufliha", "Afifa", 100);
        scheduler.createSchedule(GROUP, "Mufliha", "MONTHLY", 0, "REMINDER", MEMBERS, TODAY);
        scheduler.createSchedule(GROUP, "Mufliha", "WEEKLY", 5, "REMINDER", MEMBERS, TODAY);

        DashboardSummary summary = service.getSummary(GROUP, MEMBERS, TODAY);

        assertFalse(summary.isSettledUp());
        assertEquals(1, summary.getPaymentsNeeded());
        assertEquals(0, new java.math.BigDecimal("100.00").compareTo(summary.getAmountToSettle()));
        assertEquals(2, summary.getActiveSchedules());
        assertEquals(LocalDate.of(2026, 11, 20), summary.getNextScheduledRun()); // the Friday
    }
}
