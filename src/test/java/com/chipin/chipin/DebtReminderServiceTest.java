package com.chipin.chipin;

import com.chipin.chipin.dto.DebtReminderDTO;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.dto.OverdueDebtViewDTO;
import com.chipin.chipin.model.*;
import com.chipin.chipin.repository.*;
import com.chipin.chipin.service.*;
import com.chipin.chipin.support.InMemoryRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class DebtReminderServiceTest {

    private static final String GROUP = "group_01";
    private static final byte[] VALID_PNG = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x00};

    private ExpenseRepository expenseRepository;
    private DebtSettlementRepository settlementRepository;
    private DebtSimplificationService debtService;
    private PaymentVerificationRepository verificationRepository;
    private InstallmentPlanRepository planRepository;
    private InstallmentScheduleItemRepository itemRepository;
    private DebtDueDateRepository dueDateRepository;
    private DebtReminderRepository reminderRepository;
    private VerificationAuthorizationService authService;

    private PaymentVerificationService verificationService;
    private InstallmentPlanService installmentPlanService;
    private DebtReminderService reminderService;
    private DebtReminderSchedulerJob schedulerJob;

    private final Map<Long, PaymentVerification> verificationStore = new LinkedHashMap<>();
    private final Map<Long, InstallmentPlan> planStore = new LinkedHashMap<>();
    private final Map<Long, InstallmentScheduleItem> itemStore = new LinkedHashMap<>();
    private final Map<Long, DebtDueDate> dueDateStore = new LinkedHashMap<>();
    private final Map<Long, DebtReminder> reminderStore = new LinkedHashMap<>();
    private final List<Path> uploadedFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        verificationStore.clear();
        planStore.clear();
        itemStore.clear();
        dueDateStore.clear();
        reminderStore.clear();
        uploadedFiles.clear();

        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        expenseRepository = InMemoryRepository.create(ExpenseRepository.class);
        settlementRepository = InMemoryRepository.create(DebtSettlementRepository.class);
        RoundUpService roundUpService = new RoundUpService(
                InMemoryRepository.create(RoundUpSettingsRepository.class),
                InMemoryRepository.create(RoundUpSavingRepository.class));

        verificationRepository = mock(PaymentVerificationRepository.class);
        planRepository = mock(InstallmentPlanRepository.class);
        itemRepository = mock(InstallmentScheduleItemRepository.class);
        dueDateRepository = mock(DebtDueDateRepository.class);
        reminderRepository = mock(DebtReminderRepository.class);

        wireVerificationRepository();
        wirePlanRepository();
        wireItemRepository();
        wireDueDateRepository();
        wireReminderRepository();

        debtService = new DebtSimplificationService(expenseRepository, settlementRepository, roundUpService, verificationRepository);
        authService = new VerificationAuthorizationService("Afifa");

        AtomicReference<List<PaymentVerificationLifecycleListener>> listenersRef = new AtomicReference<>(List.of());
        PaymentVerificationLifecycleListener fanoutListener = new PaymentVerificationLifecycleListener() {
            @Override
            public void onVerificationConfirmed(PaymentVerification verification) {
                for (PaymentVerificationLifecycleListener l : listenersRef.get()) {
                    l.onVerificationConfirmed(verification);
                }
            }
            @Override
            public void onVerificationRejected(PaymentVerification verification) {
                for (PaymentVerificationLifecycleListener l : listenersRef.get()) {
                    l.onVerificationRejected(verification);
                }
            }
            @Override
            public void onVerificationDisputed(PaymentVerification verification) {
                for (PaymentVerificationLifecycleListener l : listenersRef.get()) {
                    l.onVerificationDisputed(verification);
                }
            }
        };

        verificationService = new PaymentVerificationService(verificationRepository, debtService, authService, fanoutListener);
        installmentPlanService = new InstallmentPlanService(
                planRepository, itemRepository, verificationRepository, debtService, verificationService, authService,
                mock(TrustService.class), mock(AccountStatusService.class));
        reminderService = new DebtReminderService(
                dueDateRepository, reminderRepository, debtService, planRepository, itemRepository, authService);
        listenersRef.set(List.of(installmentPlanService, reminderService));
        schedulerJob = new DebtReminderSchedulerJob(reminderService);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clear();
        }
        for (Path p : uploadedFiles) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException ignored) {
            }
        }
    }

    private void addApprovedDebt(String creditor, String debtor, double amount) {
        Expense e = new Expense();
        e.setGroupId(GROUP);
        e.setPaidByUserId(creditor);
        e.setCategory("Shared Expense");
        e.setStatus("APPROVED");
        e.setTotalAmount(amount);
        e.setSplits(Map.of(debtor, amount));
        e.setCreatedAt(LocalDateTime.now().minusDays(1));
        expenseRepository.save(e);
    }

    private MockMultipartFile png(String name) {
        return new MockMultipartFile("file", name, "image/png", VALID_PNG);
    }

    // 1. Due date assignment & legacy pre-existing debt safe defaults (GET performs zero DB writes)
    @Test
    void dueDateAssignment_creditorOrAdminAllowed_debtorRejected_andLegacyDebtGetsReadOnlyDefaultDueDateOnGet() {
        addApprovedDebt("Afifa", "Mufliha", 1000.0);
        LocalDate today = LocalDate.of(2026, 6, 10);

        OverdueDashboardDTO initialDash = reminderService.getOverdueDashboard(GROUP, "Mufliha", today);
        assertEquals(0, initialDash.getOverdueCount());
        assertEquals(1, initialDash.getUpcomingItems().size());
        assertEquals(today.plusDays(7), initialDash.getUpcomingItems().get(0).getDueDate());
        assertEquals(OverdueStatus.UPCOMING, initialDash.getUpcomingItems().get(0).getOverdueStatus());
        verify(dueDateRepository, never()).save(any());
        verify(dueDateRepository, never()).saveAndFlush(any());

        assertThrows(SecurityException.class, () ->
                reminderService.assignDueDate(GROUP, "Mufliha", "Mufliha", "Afifa", today.plusDays(15), today, "Delay"));

        DebtDueDate updated = reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", today.plusDays(2), today, "Pay Friday");
        assertEquals(today.plusDays(2), updated.getDueDate());
        assertEquals("Pay Friday", updated.getNote());
    }

    // 2. Future, due today, overdue, partial payment remaining balance, and settled never overdue
    @Test
    void overdueDetection_tracksExactRemainingBalanceAfterPartialPaymentAndClearsWhenSettled() {
        addApprovedDebt("Afifa", "Mufliha", 1000.0);
        LocalDate baseDate = LocalDate.of(2026, 6, 1);
        LocalDate dueDate = LocalDate.of(2026, 6, 5);

        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, baseDate, null);

        OverdueDashboardDTO onDueDate = reminderService.getOverdueDashboard(GROUP, "Mufliha", dueDate);
        assertEquals(0, onDueDate.getOverdueCount());
        assertEquals(1, onDueDate.getDueTodayCount());
        assertEquals(OverdueStatus.DUE_TODAY, onDueDate.getUpcomingItems().get(0).getOverdueStatus());

        LocalDate fourDaysLate = dueDate.plusDays(4);
        OverdueDashboardDTO lateDash = reminderService.getOverdueDashboard(GROUP, "Mufliha", fourDaysLate);
        assertEquals(1, lateDash.getOverdueCount());
        assertEquals(new BigDecimal("1000.00"), lateDash.getTotalOverdueAmount());
        assertEquals(4L, lateDash.getOverdueItems().get(0).getDaysOverdue());

        debtService.recordPayment(GROUP, "Mufliha", "Afifa", new BigDecimal("400.00"), "Afifa");
        OverdueDashboardDTO partialDash = reminderService.getOverdueDashboard(GROUP, "Mufliha", fourDaysLate);
        assertEquals(1, partialDash.getOverdueCount());
        assertEquals(new BigDecimal("600.00"), partialDash.getTotalOverdueAmount());
        assertEquals(new BigDecimal("1000.00"), partialDash.getOverdueItems().get(0).getOriginalAmount());
        assertEquals(new BigDecimal("600.00"), partialDash.getOverdueItems().get(0).getRemainingAmount());

        debtService.recordPayment(GROUP, "Mufliha", "Afifa", new BigDecimal("600.00"), "Afifa");
        // GET dashboard immediately reflects settled zero balance without requiring a DB write on GET
        OverdueDashboardDTO settledDash = reminderService.getOverdueDashboard(GROUP, "Mufliha", fourDaysLate.plusDays(10));
        assertEquals(0, settledDash.getOverdueCount());
        assertEquals(0, settledDash.getUpcomingItems().size());
        assertEquals(new BigDecimal("0.00"), settledDash.getTotalOverdueAmount());
        verify(dueDateRepository, times(1)).saveAndFlush(any());
        verify(dueDateRepository, never()).save(any());

        // Write/scheduler scan transitions the settled due-date entity cleanly
        assertTrue(reminderService.processReminders(GROUP, fourDaysLate.plusDays(10)).isEmpty());
        DebtDueDate storedDueDate = dueDateStore.values().iterator().next();
        assertEquals(DueDateStatus.SETTLED, storedDueDate.getStatus());
        assertNull(storedDueDate.getActivePairKey());
    }

    // 3. Smart reminders: pre-deadline, initial overdue, follow-up, and idempotent scheduler repeat guard
    @Test
    void smartReminders_emitPreDeadlineInitialOverdueAndFollowUp_withoutDuplicatesOnRepeatedRuns() {
        addApprovedDebt("Afifa", "Mufliha", 800.0);
        LocalDate assignedOn = LocalDate.of(2026, 6, 1);
        LocalDate dueDate = LocalDate.of(2026, 6, 10);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, assignedOn, null);

        assertTrue(reminderService.processReminders(GROUP, LocalDate.of(2026, 6, 6)).isEmpty());

        List<DebtReminder> pre = reminderService.processReminders(GROUP, LocalDate.of(2026, 6, 8));
        assertEquals(1, pre.size());
        assertEquals(DebtReminderType.PRE_DEADLINE, pre.get(0).getReminderType());

        assertTrue(reminderService.processReminders(GROUP, LocalDate.of(2026, 6, 8)).isEmpty());
        assertTrue(reminderService.processReminders(GROUP, LocalDate.of(2026, 6, 9)).isEmpty());
        assertTrue(reminderService.processReminders(GROUP, dueDate).isEmpty());

        List<DebtReminder> initial = reminderService.processReminders(GROUP, dueDate.plusDays(1));
        assertEquals(1, initial.size());
        assertEquals(DebtReminderType.OVERDUE_INITIAL, initial.get(0).getReminderType());
        assertEquals(1L, initial.get(0).getDaysOverdueAtSend());

        assertTrue(reminderService.processReminders(GROUP, dueDate.plusDays(1)).isEmpty());

        List<DebtReminder> followUp = reminderService.processReminders(GROUP, dueDate.plusDays(4));
        assertEquals(1, followUp.size());
        assertEquals(DebtReminderType.OVERDUE_FOLLOWUP, followUp.get(0).getReminderType());
        assertEquals(4L, followUp.get(0).getDaysOverdueAtSend());

        assertTrue(reminderService.processReminders(GROUP, dueDate.plusDays(5)).isEmpty());

        // Scheduler job runs safely and idempotently against current date without throwing or duplicating existing items
        schedulerJob.runDaily();
        schedulerJob.runDaily();
        assertTrue(reminderService.getAuthorizedReminderHistory(GROUP, "Mufliha", null).size() >= 3);
    }

    // 4. Persistent reminder history survives settlement + acknowledgment authorization
    @Test
    void persistentHistory_retainedAfterSettlement_andOnlyDebtorCanAcknowledge() {
        addApprovedDebt("Afifa", "Mufliha", 500.0);
        LocalDate dueDate = LocalDate.of(2026, 6, 10);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, LocalDate.of(2026, 6, 1), null);

        List<DebtReminder> emitted = reminderService.processReminders(GROUP, dueDate.plusDays(2));
        assertEquals(1, emitted.size());
        Long reminderId = emitted.get(0).getId();

        assertThrows(SecurityException.class, () -> reminderService.acknowledgeReminder(GROUP, reminderId, "Afifa"));
        assertThrows(SecurityException.class, () -> reminderService.acknowledgeReminder(GROUP, reminderId, "Musarrat"));

        assertThrows(SecurityException.class, () ->
                reminderService.getAuthorizedReminderHistory(GROUP, "Musarrat", "Mufliha"));
        assertTrue(reminderService.getAuthorizedReminderHistory(GROUP, "Musarrat", null).isEmpty());

        assertEquals(1, reminderService.getAuthorizedReminderHistory(GROUP, "Afifa", "Mufliha").size());
        DebtReminder ack = reminderService.acknowledgeReminder(GROUP, reminderId, "Mufliha");
        assertEquals(ReminderDeliveryStatus.ACKNOWLEDGED, ack.getDeliveryStatus());
        assertNotNull(ack.getAcknowledgedAt());

        debtService.recordPayment(GROUP, "Mufliha", "Afifa", new BigDecimal("500.00"), "Afifa");
        reminderService.processReminders(GROUP, dueDate.plusDays(10));
        List<DebtReminderDTO> retainedHistory = reminderService.getAuthorizedReminderHistory(GROUP, "Mufliha", null);
        assertEquals(1, retainedHistory.size());
        assertEquals(ReminderDeliveryStatus.ACKNOWLEDGED, retainedHistory.get(0).getDeliveryStatus());
    }

    // 5. Cross-group and outsider authorization enforcement
    @Test
    void crossGroupAndOutsiderAccess_blockedWithSecurityException() {
        assertThrows(SecurityException.class, () ->
                reminderService.getOverdueDashboard("group_99", "Mufliha", LocalDate.of(2026, 6, 10)));
        assertThrows(SecurityException.class, () ->
                reminderService.getOverdueDashboard(GROUP, "OutsiderUser", LocalDate.of(2026, 6, 10)));
        assertThrows(SecurityException.class, () ->
                reminderService.getAuthorizedReminderHistory("group_99", "Afifa", null));
    }

    // 6. Real Feature 12 PaymentVerification integration (rejected/disputed & partial confirm keep ACTIVE; full confirm settles due date & preserves history)
    @Test
    void feature12Integration_rejectedDisputedPartialAndFullConfirmedClaims_lifecycleListenerExactBehavior() throws IOException {
        addApprovedDebt("Afifa", "Mufliha", 900.0);
        LocalDate dueDate = LocalDate.of(2026, 6, 5);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, LocalDate.of(2026, 6, 1), null);
        LocalDate checkDate = dueDate.plusDays(3);

        // Emit an overdue reminder before any settlement so we verify persistent history retention after settlement
        List<DebtReminder> beforePay = reminderService.processReminders(GROUP, checkDate);
        assertEquals(1, beforePay.size());

        // 1) Rejected AND Disputed claim must NOT settle the debt or clear DebtDueDate
        PaymentVerification rejectedClaim = verificationService.createVerificationRequest(
                GROUP, "Mufliha", "Afifa",
                new BigDecimal("900.00"), LocalDate.now(), "bKash", "TX-REJ", null, png("r1.png"));
        verificationService.rejectPayment(rejectedClaim.getId(), "Afifa", "Unreadable slip");
        verificationService.disputeRejection(rejectedClaim.getId(), "Mufliha", "Clear screenshot attached");
        assertEquals(VerificationStatus.DISPUTED, verificationStore.get(rejectedClaim.getId()).getStatus());

        OverdueDashboardDTO afterDispute = reminderService.getOverdueDashboard(GROUP, "Mufliha", checkDate);
        assertEquals(1, afterDispute.getOverdueCount());
        assertEquals(new BigDecimal("900.00"), afterDispute.getTotalOverdueAmount());
        DebtDueDate dueAfterDispute = dueDateStore.values().iterator().next();
        assertEquals(DueDateStatus.ACTIVE, dueAfterDispute.getStatus());
        assertNotNull(dueAfterDispute.getActivePairKey());

        // Admin rejects the disputed claim so debtor can submit valid partial and final payments
        verificationService.adminResolve(rejectedClaim.getId(), "Afifa", "REJECT", "Confirmed blurry");

        // 2) Confirmed PARTIAL payment (400.00) reduces remaining debt to 500.00 but MUST keep DebtDueDate ACTIVE
        PaymentVerification partialClaim = verificationService.createVerificationRequest(
                GROUP, "Mufliha", "Afifa",
                new BigDecimal("400.00"), LocalDate.now(), "bKash", "TX-PART", null, png("r2.png"));
        verificationService.confirmPayment(partialClaim.getId(), "Afifa");

        OverdueDashboardDTO afterPartial = reminderService.getOverdueDashboard(GROUP, "Mufliha", checkDate);
        assertEquals(1, afterPartial.getOverdueCount());
        assertEquals(new BigDecimal("500.00"), afterPartial.getTotalOverdueAmount());
        DebtDueDate dueAfterPartial = dueDateStore.values().iterator().next();
        assertEquals(DueDateStatus.ACTIVE, dueAfterPartial.getStatus());
        assertNotNull(dueAfterPartial.getActivePairKey());

        // 3) Confirmed FULL remaining payment (500.00) settles ledger + transitions DebtDueDate -> SETTLED cleanly
        PaymentVerification finalClaim = verificationService.createVerificationRequest(
                GROUP, "Mufliha", "Afifa",
                new BigDecimal("500.00"), LocalDate.now(), "bKash", "TX-OK", null, png("r3.png"));
        verificationService.confirmPayment(finalClaim.getId(), "Afifa");

        OverdueDashboardDTO afterConfirm = reminderService.getOverdueDashboard(GROUP, "Mufliha", checkDate);
        assertEquals(0, afterConfirm.getOverdueCount());
        assertEquals(new BigDecimal("0.00"), afterConfirm.getTotalOverdueAmount());
        DebtDueDate dueAfterFull = dueDateStore.values().iterator().next();
        assertEquals(DueDateStatus.SETTLED, dueAfterFull.getStatus());
        assertNull(dueAfterFull.getActivePairKey());
        assertNotNull(dueAfterFull.getSettledAt());
        assertTrue(reminderService.processReminders(GROUP, checkDate).isEmpty());

        // History created prior to settlement must remain permanently accessible
        List<DebtReminderDTO> retainedHistory = reminderService.getAuthorizedReminderHistory(GROUP, "Mufliha", null);
        assertEquals(1, retainedHistory.size());

        // Repeated confirmation attempt rejected by Feature 12; only 2 ledger settlements (400 + 500) exist
        assertThrows(IllegalStateException.class, () ->
                verificationService.confirmPayment(finalClaim.getId(), "Afifa"));
        assertEquals(2, settlementRepository.findByGroupIdOrderBySettledAtDesc(GROUP).size());
    }

    // 7. Real Feature 13 InstallmentPlan integration (suppresses pair duplicate, tracks per-installment deadlines)
    @Test
    void feature13Integration_activeInstallmentPlanTracksInstallmentDeadlinesWithoutDuplicatePairReminder() {
        addApprovedDebt("Afifa", "Mufliha", 3000.0);
        LocalDate baseDate = LocalDate.now();
        LocalDate pairDueDate = baseDate.plusDays(1);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", pairDueDate, baseDate, null);

        LocalDate firstInstallmentDue = baseDate.plusDays(5);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Mufliha", "Mufliha", "Afifa",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, firstInstallmentDue, "3 parts");
        InstallmentPlan activePlan = installmentPlanService.approvePlan(GROUP, plan.getId(), "Afifa", "Approved");

        LocalDate today = firstInstallmentDue.plusDays(2);
        OverdueDashboardDTO dash = reminderService.getOverdueDashboard(GROUP, "Mufliha", today);

        assertEquals(1, dash.getOverdueCount());
        OverdueDebtViewDTO overdueInst = dash.getOverdueItems().get(0);
        assertTrue(overdueInst.isGovernedByInstallmentPlan());
        assertEquals(ReminderTargetType.INSTALLMENT_ITEM, overdueInst.getTargetType());
        assertEquals(1, overdueInst.getInstallmentNumber());
        assertEquals(new BigDecimal("1000.00"), overdueInst.getRemainingAmount());
        assertEquals(2L, overdueInst.getDaysOverdue());
        assertEquals(activePlan.getId(), overdueInst.getInstallmentPlanId());

        List<DebtReminder> emitted = reminderService.processReminders(GROUP, today);
        assertEquals(1, emitted.size());
        assertEquals(ReminderTargetType.INSTALLMENT_ITEM, emitted.get(0).getTargetType());
    }

    // 8. Concurrent reminder processing safety under unique idempotency constraint
    @Test
    void concurrentReminderScan_twoWorkersRace_producesSingleReminderWithoutFailure() throws Exception {
        addApprovedDebt("Afifa", "Mufliha", 750.0);
        LocalDate dueDate = LocalDate.of(2026, 6, 5);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, LocalDate.of(2026, 6, 1), null);
        LocalDate overdueDay = dueDate.plusDays(1);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try {
            Callable<List<DebtReminder>> worker = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return reminderService.processReminders(GROUP, overdueDay);
            };
            Future<List<DebtReminder>> f1 = pool.submit(worker);
            Future<List<DebtReminder>> f2 = pool.submit(worker);

            List<DebtReminder> r1 = f1.get(10, TimeUnit.SECONDS);
            List<DebtReminder> r2 = f2.get(10, TimeUnit.SECONDS);

            assertEquals(1, r1.size() + r2.size(), "Exactly one concurrent worker should insert the reminder");
            assertEquals(1, reminderStore.size(), "Idempotency constraint must guarantee at most 1 persisted reminder");
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    // 9. Regression for MEDIUM finding: first scan at >= dueDate + 4 days must NOT allow same-day follow-up
    @Test
    void lateFirstScanAtDayFourOverdue_sameDaySecondScanSuppressed_nextEligibleFollowUpCreated() {
        addApprovedDebt("Afifa", "Mufliha", 750.0);
        LocalDate dueDate = LocalDate.of(2026, 6, 5);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, LocalDate.of(2026, 6, 1), null);

        LocalDate firstOverdueScanDate = dueDate.plusDays(4);
        List<DebtReminder> firstScan = reminderService.processReminders(GROUP, firstOverdueScanDate);
        assertEquals(1, firstScan.size());
        assertEquals(DebtReminderType.OVERDUE_INITIAL, firstScan.get(0).getReminderType());

        // Second scan on the exact same date -> follow-up MUST be suppressed
        List<DebtReminder> sameDaySecondScan = reminderService.processReminders(GROUP, firstOverdueScanDate);
        assertTrue(sameDaySecondScan.isEmpty(), "Same-day repeat scan must not emit immediate OVERDUE_FOLLOWUP");
        assertEquals(1, reminderStore.size());

        // Next day (< 3-day repeat window) -> still suppressed
        assertTrue(reminderService.processReminders(GROUP, dueDate.plusDays(5)).isEmpty());

        // Next eligible date (3 days after initial overdue alert) -> follow-up emitted cleanly
        LocalDate nextEligible = dueDate.plusDays(7);
        List<DebtReminder> followUp = reminderService.processReminders(GROUP, nextEligible);
        assertEquals(1, followUp.size());
        assertEquals(DebtReminderType.OVERDUE_FOLLOWUP, followUp.get(0).getReminderType());
        assertEquals(7L, followUp.get(0).getDaysOverdueAtSend());
        assertEquals(2, reminderStore.size());
    }

    // 10. Concurrent race at dueDate + 4 days: losing worker must not cascade into OVERDUE_FOLLOWUP
    @Test
    void concurrentLateScanAtDayFourOverdue_producesOnlyInitialReminderWithoutSameDayFollowUp() throws Exception {
        addApprovedDebt("Afifa", "Mufliha", 750.0);
        LocalDate dueDate = LocalDate.of(2026, 6, 5);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, LocalDate.of(2026, 6, 1), null);
        LocalDate dayFour = dueDate.plusDays(4);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try {
            Callable<List<DebtReminder>> worker = () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return reminderService.processReminders(GROUP, dayFour);
            };
            Future<List<DebtReminder>> f1 = pool.submit(worker);
            Future<List<DebtReminder>> f2 = pool.submit(worker);

            List<DebtReminder> r1 = f1.get(10, TimeUnit.SECONDS);
            List<DebtReminder> r2 = f2.get(10, TimeUnit.SECONDS);

            assertEquals(1, r1.size() + r2.size());
            assertEquals(1, reminderStore.size());
            DebtReminder persisted = reminderStore.values().iterator().next();
            assertEquals(DebtReminderType.OVERDUE_INITIAL, persisted.getReminderType());
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    // 11. Deterministic interleaving reproducing the exact pre-save / existsByIdempotencyKey race
    @Test
    void deterministicInterleavingAtDayFour_whenWinnerInsertsInitialBeforeLoserIdempotencyCheck_noFollowUpCreated() throws Exception {
        addApprovedDebt("Afifa", "Mufliha", 750.0);
        LocalDate dueDate = LocalDate.of(2026, 6, 5);
        reminderService.assignDueDate(GROUP, "Afifa", "Mufliha", "Afifa", dueDate, LocalDate.of(2026, 6, 1), null);
        LocalDate dayFour = dueDate.plusDays(4);

        CountDownLatch loserReadEmptyHistory = new CountDownLatch(1);
        CountDownLatch winnerCommittedInitial = new CountDownLatch(1);

        // Force Thread B (loser) to observe lastOverdueSentDate == null first, wait until Thread A inserts
        // OVERDUE_INITIAL into reminderStore, and only then run existsByIdempotencyKey(OVERDUE_INITIAL).
        when(reminderRepository.existsByIdempotencyKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            if ("worker-loser".equals(Thread.currentThread().getName()) && key.endsWith(":OVERDUE_INITIAL")) {
                loserReadEmptyHistory.countDown();
                assertTrue(winnerCommittedInitial.await(5, TimeUnit.SECONDS), "Winner did not insert in time");
            }
            synchronized (reminderStore) {
                return reminderStore.values().stream().anyMatch(r -> key.equals(r.getIdempotencyKey()));
            }
        });

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<List<DebtReminder>> loserFuture = pool.submit(() -> {
                String prev = Thread.currentThread().getName();
                Thread.currentThread().setName("worker-loser");
                try {
                    return reminderService.processReminders(GROUP, dayFour);
                } finally {
                    Thread.currentThread().setName(prev);
                }
            });

            Future<List<DebtReminder>> winnerFuture = pool.submit(() -> {
                assertTrue(loserReadEmptyHistory.await(5, TimeUnit.SECONDS), "Loser did not reach barrier");
                List<DebtReminder> res = reminderService.processReminders(GROUP, dayFour);
                winnerCommittedInitial.countDown();
                return res;
            });

            List<DebtReminder> winnerResult = winnerFuture.get(10, TimeUnit.SECONDS);
            List<DebtReminder> loserResult = loserFuture.get(10, TimeUnit.SECONDS);

            assertEquals(1, winnerResult.size());
            assertTrue(loserResult.isEmpty(), "Loser must not cascade into same-day OVERDUE_FOLLOWUP");
            assertEquals(1, reminderStore.size());
            assertEquals(DebtReminderType.OVERDUE_INITIAL, reminderStore.values().iterator().next().getReminderType());
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }
    }

    private void wireVerificationRepository() {
        AtomicLong seq = new AtomicLong(1);
        when(verificationRepository.saveAndFlush(any(PaymentVerification.class))).thenAnswer(inv -> {
            PaymentVerification pv = inv.getArgument(0);
            if (pv.getId() == null) pv.setId(seq.getAndIncrement());
            if (pv.getActiveClaimKey() != null) {
                for (PaymentVerification existing : verificationStore.values()) {
                    if (!Objects.equals(existing.getId(), pv.getId())
                            && pv.getActiveClaimKey().equals(existing.getActiveClaimKey())) {
                        throw new DataIntegrityViolationException("duplicate key",
                                new ConstraintViolationException("dup", new SQLException("23505", "23505"),
                                        PaymentVerification.ACTIVE_CLAIM_CONSTRAINT));
                    }
                }
            }
            verificationStore.put(pv.getId(), pv);
            if (pv.getStoredFileName() != null) {
                uploadedFiles.add(Paths.get("uploads", "payment_evidence", pv.getStoredFileName()));
            }
            return pv;
        });
        when(verificationRepository.save(any(PaymentVerification.class))).thenAnswer(inv -> {
            PaymentVerification pv = inv.getArgument(0);
            if (pv.getId() == null) pv.setId(seq.getAndIncrement());
            verificationStore.put(pv.getId(), pv);
            return pv;
        });
        when(verificationRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(verificationStore.get((Long) inv.getArgument(0))));
        when(verificationRepository.findByIdForUpdate(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(verificationStore.get((Long) inv.getArgument(0))));
        when(verificationRepository.findByActiveClaimKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return verificationStore.values().stream().filter(v -> key.equals(v.getActiveClaimKey())).findFirst();
        });
        when(verificationRepository.existsByActiveClaimKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return verificationStore.values().stream().anyMatch(v -> key.equals(v.getActiveClaimKey()));
        });
        when(verificationRepository.existsByLinkedSettlementId(anyLong())).thenAnswer(inv -> {
            Long sid = inv.getArgument(0);
            return verificationStore.values().stream().anyMatch(v -> Objects.equals(sid, v.getLinkedSettlementId()));
        });
    }

    private void wirePlanRepository() {
        AtomicLong seq = new AtomicLong(1);
        when(planRepository.saveAndFlush(any(InstallmentPlan.class))).thenAnswer(inv -> storePlan(inv.getArgument(0), seq));
        when(planRepository.save(any(InstallmentPlan.class))).thenAnswer(inv -> storePlan(inv.getArgument(0), seq));
        when(planRepository.findById(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(planStore.get((Long) inv.getArgument(0))));
        when(planRepository.findByIdForUpdate(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(planStore.get((Long) inv.getArgument(0))));
        when(planRepository.existsByActivePlanKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return planStore.values().stream().anyMatch(p -> key.equals(p.getActivePlanKey()));
        });
        when(planRepository.findByActivePlanKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return planStore.values().stream().filter(p -> key.equals(p.getActivePlanKey())).findFirst();
        });
        when(planRepository.existsActivePlanNormalized(anyString(), anyString(), anyString(), anyCollection())).thenAnswer(inv -> {
            String g = ((String) inv.getArgument(0)).trim().toLowerCase(Locale.ROOT);
            String f = ((String) inv.getArgument(1)).trim().toLowerCase(Locale.ROOT);
            String t = ((String) inv.getArgument(2)).trim().toLowerCase(Locale.ROOT);
            Collection<InstallmentPlanStatus> statuses = inv.getArgument(3);
            return planStore.values().stream().anyMatch(p ->
                    p.getGroupId().trim().equalsIgnoreCase(g)
                            && p.getFromUserId().trim().equalsIgnoreCase(f)
                            && p.getToUserId().trim().equalsIgnoreCase(t)
                            && statuses.contains(p.getStatus()));
        });
        when(planRepository.findByGroupIdOrderByCreatedAtDesc(anyString())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            return planStore.values().stream()
                    .filter(p -> p.getGroupId().equals(g))
                    .sorted(Comparator.comparing(InstallmentPlan::getCreatedAt).reversed())
                    .toList();
        });
        when(planRepository.findByGroupIdAndStatus(anyString(), any())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            InstallmentPlanStatus st = inv.getArgument(1);
            return planStore.values().stream()
                    .filter(p -> p.getGroupId().equals(g) && p.getStatus() == st)
                    .toList();
        });
    }

    private InstallmentPlan storePlan(InstallmentPlan plan, AtomicLong seq) {
        if (plan.getId() == null) plan.setId(seq.getAndIncrement());
        planStore.put(plan.getId(), plan);
        return plan;
    }

    private void wireItemRepository() {
        AtomicLong seq = new AtomicLong(1);
        when(itemRepository.saveAndFlush(any(InstallmentScheduleItem.class))).thenAnswer(inv -> storeItem(inv.getArgument(0), seq));
        when(itemRepository.save(any(InstallmentScheduleItem.class))).thenAnswer(inv -> storeItem(inv.getArgument(0), seq));
        when(itemRepository.saveAll(anyIterable())).thenAnswer(inv -> {
            List<InstallmentScheduleItem> list = new ArrayList<>();
            for (Object o : (Iterable<?>) inv.getArgument(0)) {
                list.add(storeItem((InstallmentScheduleItem) o, seq));
            }
            return list;
        });
        when(itemRepository.findByIdForUpdate(anyLong())).thenAnswer(inv ->
                Optional.ofNullable(itemStore.get((Long) inv.getArgument(0))));
        when(itemRepository.findByPlanIdOrderByInstallmentNumberAsc(anyLong())).thenAnswer(inv -> {
            Long pid = inv.getArgument(0);
            return itemStore.values().stream()
                    .filter(i -> i.getPlan() != null && Objects.equals(pid, i.getPlan().getId()))
                    .sorted(Comparator.comparingInt(InstallmentScheduleItem::getInstallmentNumber))
                    .toList();
        });
        when(itemRepository.findByLinkedVerificationId(anyLong())).thenAnswer(inv -> {
            Long vid = inv.getArgument(0);
            return itemStore.values().stream().filter(i -> Objects.equals(vid, i.getLinkedVerificationId())).findFirst();
        });
        when(itemRepository.existsByLinkedSettlementId(anyLong())).thenAnswer(inv -> {
            Long sid = inv.getArgument(0);
            return itemStore.values().stream().anyMatch(i -> Objects.equals(sid, i.getLinkedSettlementId()));
        });
        when(itemRepository.existsBySettledVerificationId(anyLong())).thenAnswer(inv -> {
            Long vid = inv.getArgument(0);
            return itemStore.values().stream().anyMatch(i -> Objects.equals(vid, i.getSettledVerificationId()));
        });
    }

    private InstallmentScheduleItem storeItem(InstallmentScheduleItem item, AtomicLong seq) {
        if (item.getId() == null) item.setId(seq.getAndIncrement());
        itemStore.put(item.getId(), item);
        return item;
    }

    private void wireDueDateRepository() {
        AtomicLong seq = new AtomicLong(1);
        org.mockito.stubbing.Answer<DebtDueDate> saveAnswer = inv -> {
            DebtDueDate d = inv.getArgument(0);
            synchronized (dueDateStore) {
                if (d.getId() == null) {
                    d.setId(seq.getAndIncrement());
                }
                if (d.getActivePairKey() != null) {
                    for (DebtDueDate existing : dueDateStore.values()) {
                        if (!Objects.equals(existing.getId(), d.getId())
                                && d.getActivePairKey().equals(existing.getActivePairKey())) {
                            throw new DataIntegrityViolationException("duplicate active pair",
                                    new ConstraintViolationException("dup", new SQLException("23505", "23505"),
                                            DebtDueDate.ACTIVE_PAIR_CONSTRAINT));
                        }
                    }
                }
                dueDateStore.put(d.getId(), d);
            }
            return d;
        };
        when(dueDateRepository.save(any())).thenAnswer(saveAnswer);
        when(dueDateRepository.saveAndFlush(any())).thenAnswer(saveAnswer);
        when(dueDateRepository.findByActivePairKey(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            synchronized (dueDateStore) {
                return dueDateStore.values().stream().filter(d -> k.equals(d.getActivePairKey())).findFirst();
            }
        });
        when(dueDateRepository.findByGroupIdAndStatusOrderByDueDateAsc(anyString(), any())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            DueDateStatus st = inv.getArgument(1);
            synchronized (dueDateStore) {
                return dueDateStore.values().stream()
                        .filter(d -> g.equals(d.getGroupId()) && st == d.getStatus())
                        .sorted(Comparator.comparing(DebtDueDate::getDueDate))
                        .toList();
            }
        });
        when(dueDateRepository.findByStatus(any())).thenAnswer(inv -> {
            DueDateStatus st = inv.getArgument(0);
            synchronized (dueDateStore) {
                return dueDateStore.values().stream().filter(d -> st == d.getStatus()).toList();
            }
        });
    }

    private void wireReminderRepository() {
        AtomicLong seq = new AtomicLong(1);
        org.mockito.stubbing.Answer<DebtReminder> saveAnswer = inv -> {
            DebtReminder r = inv.getArgument(0);
            synchronized (reminderStore) {
                if (r.getId() == null) {
                    r.setId(seq.getAndIncrement());
                }
                if (r.getIdempotencyKey() != null) {
                    for (DebtReminder existing : reminderStore.values()) {
                        if (!Objects.equals(existing.getId(), r.getId())
                                && r.getIdempotencyKey().equals(existing.getIdempotencyKey())) {
                            throw new DataIntegrityViolationException("duplicate idempotency key",
                                    new ConstraintViolationException("dup", new SQLException("23505", "23505"),
                                            DebtReminder.IDEMPOTENCY_CONSTRAINT));
                        }
                    }
                }
                reminderStore.put(r.getId(), r);
            }
            return r;
        };
        when(reminderRepository.save(any())).thenAnswer(saveAnswer);
        when(reminderRepository.saveAndFlush(any())).thenAnswer(saveAnswer);
        when(reminderRepository.existsByIdempotencyKey(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            synchronized (reminderStore) {
                return reminderStore.values().stream().anyMatch(r -> k.equals(r.getIdempotencyKey()));
            }
        });
        when(reminderRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            synchronized (reminderStore) {
                return Optional.ofNullable(reminderStore.get(id));
            }
        });
        when(reminderRepository.findByGroupIdOrderByCreatedAtDescIdDesc(anyString())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            synchronized (reminderStore) {
                return reminderStore.values().stream()
                        .filter(r -> g.equals(r.getGroupId()))
                        .sorted(Comparator.comparing(DebtReminder::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(DebtReminder::getId, Comparator.reverseOrder()))
                        .toList();
            }
        });
        when(reminderRepository.findByGroupIdAndDebtorUserIdOrderByCreatedAtDescIdDesc(anyString(), anyString())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            String debtor = inv.getArgument(1);
            synchronized (reminderStore) {
                return reminderStore.values().stream()
                        .filter(r -> g.equals(r.getGroupId()) && debtor.equalsIgnoreCase(r.getDebtorUserId()))
                        .sorted(Comparator.comparing(DebtReminder::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(DebtReminder::getId, Comparator.reverseOrder()))
                        .toList();
            }
        });
        when(reminderRepository.findByGroupIdAndDebtorUserIdAndDeliveryStatusOrderByCreatedAtDescIdDesc(
                anyString(), anyString(), any())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            String debtor = inv.getArgument(1);
            ReminderDeliveryStatus st = inv.getArgument(2);
            synchronized (reminderStore) {
                return reminderStore.values().stream()
                        .filter(r -> g.equals(r.getGroupId()) && debtor.equalsIgnoreCase(r.getDebtorUserId()) && st == r.getDeliveryStatus())
                        .toList();
            }
        });
        when(reminderRepository.findByTargetTypeAndTargetIdAndDueDateSnapshotOrderByCreatedAtDescIdDesc(
                any(), anyLong(), any())).thenAnswer(inv -> {
            ReminderTargetType tt = inv.getArgument(0);
            Long tid = inv.getArgument(1);
            LocalDate d = inv.getArgument(2);
            synchronized (reminderStore) {
                return reminderStore.values().stream()
                        .filter(r -> tt == r.getTargetType() && Objects.equals(tid, r.getTargetId()) && Objects.equals(d, r.getDueDateSnapshot()))
                        .sorted(Comparator.comparing(DebtReminder::getCreatedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                                .thenComparing(DebtReminder::getId, Comparator.reverseOrder()))
                        .toList();
            }
        });
    }
}
