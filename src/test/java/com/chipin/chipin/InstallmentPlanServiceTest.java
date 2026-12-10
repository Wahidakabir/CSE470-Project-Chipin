package com.chipin.chipin;

import com.chipin.chipin.dto.InstallmentPlanResponseDTO;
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
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class InstallmentPlanServiceTest {

    private static final String GROUP = "group_01";
    private static final List<String> MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");
    private static final byte[] VALID_PNG = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x00};

    private ExpenseRepository expenseRepository;
    private DebtSettlementRepository settlementRepository;
    private DebtSimplificationService debtService;
    private PaymentVerificationRepository verificationRepository;
    private InstallmentPlanRepository planRepository;
    private InstallmentScheduleItemRepository itemRepository;
    private PaymentVerificationService verificationService;
    private InstallmentPlanService installmentPlanService;

    private final Map<Long, PaymentVerification> verificationStore = new LinkedHashMap<>();
    private final Map<Long, InstallmentPlan> planStore = new LinkedHashMap<>();
    private final Map<Long, InstallmentScheduleItem> itemStore = new LinkedHashMap<>();
    private final List<Path> uploadedFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        verificationStore.clear();
        planStore.clear();
        itemStore.clear();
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

        wireVerificationRepository();
        wirePlanRepository();
        wireItemRepository();

        debtService = new DebtSimplificationService(expenseRepository, settlementRepository, roundUpService, verificationRepository);
        VerificationAuthorizationService authService = new VerificationAuthorizationService("Afifa");

        AtomicReference<PaymentVerificationLifecycleListener> listenerRef = new AtomicReference<>();
        PaymentVerificationLifecycleListener forwarder = new PaymentVerificationLifecycleListener() {
            @Override public void onVerificationConfirmed(PaymentVerification v) { listenerRef.get().onVerificationConfirmed(v); }
            @Override public void onVerificationRejected(PaymentVerification v) { listenerRef.get().onVerificationRejected(v); }
            @Override public void onVerificationDisputed(PaymentVerification v) { listenerRef.get().onVerificationDisputed(v); }
        };

        verificationService = new PaymentVerificationService(verificationRepository, debtService, authService, forwarder);
        installmentPlanService = new InstallmentPlanService(
                planRepository, itemRepository, verificationRepository, debtService, verificationService, authService,
                mock(TrustService.class), mock(AccountStatusService.class));
        listenerRef.set(installmentPlanService);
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

    // 1. Valid installment request
    @Test
    void requestPlan_validDebt_createsPendingApprovalWithAuthoritativeDebt() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);

        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY,
                LocalDate.now().plusDays(10), "Monthly plan"
        );

        assertNotNull(plan.getId());
        assertEquals(InstallmentPlanStatus.PENDING_APPROVAL, plan.getStatus());
        assertEquals(new BigDecimal("3000.00"), plan.getTotalDebtSnapshot());
        assertEquals(new BigDecimal("1000.00"), plan.getProposedInstallmentAmount());
        assertEquals("group_01:afifa:mufliha", plan.getActivePlanKey());
        assertTrue(itemRepository.findByPlanIdOrderByInstallmentNumberAsc(plan.getId()).isEmpty(),
                "Schedule must not be generated prior to creditor approval");
    }

    // 2. Invalid or nonexistent debt
    @Test
    void requestPlan_nonexistentDebt_rejected() {
        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                installmentPlanService.requestPlan(
                        GROUP, "Afifa", "Afifa", "Mufliha",
                        new BigDecimal("500.00"), InstallmentFrequency.MONTHLY,
                        LocalDate.now().plusDays(7), null
                )
        );
        assertTrue(ex.getMessage().contains("No outstanding debt exists"));
    }

    // 3. Unauthorized debtor request
    @Test
    void requestPlan_unauthorizedUserActingForDebtor_rejected() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);

        assertThrows(SecurityException.class, () ->
                installmentPlanService.requestPlan(
                        GROUP, "Musarrat", "Afifa", "Mufliha",
                        new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY,
                        LocalDate.now().plusDays(7), null
                )
        );
    }

    // 4. Installment amount greater than outstanding debt
    @Test
    void requestPlan_installmentGreaterThanDebt_rejected() {
        addApprovedDebt("Mufliha", "Afifa", 1200.0);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                installmentPlanService.requestPlan(
                        GROUP, "Afifa", "Afifa", "Mufliha",
                        new BigDecimal("1500.00"), InstallmentFrequency.MONTHLY,
                        LocalDate.now().plusDays(7), null
                )
        );
        assertTrue(ex.getMessage().contains("cannot exceed"));
    }

    // 5 & 8 & 9. Creditor approval, schedule generation, and final installment remainder
    @Test
    void approvePlan_validCreditor_generatesExactScheduleWithFinalRemainder() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        LocalDate firstDue = LocalDate.now().plusMonths(1);

        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1100.00"), InstallmentFrequency.MONTHLY, firstDue, null
        );

        InstallmentPlan approved = installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "Approved");

        assertEquals(InstallmentPlanStatus.ACTIVE, approved.getStatus());
        assertEquals("Mufliha", approved.getDecisionByUserId());
        assertNotNull(approved.getDecidedAt());

        List<InstallmentScheduleItem> items = installmentPlanService.getScheduleForPlan(plan.getId());
        assertEquals(3, items.size());
        assertEquals(new BigDecimal("1100.00"), items.get(0).getScheduledAmount());
        assertEquals(new BigDecimal("1100.00"), items.get(1).getScheduledAmount());
        assertEquals(new BigDecimal("800.00"), items.get(2).getScheduledAmount());
        assertEquals(firstDue, items.get(0).getDueDate());
        assertEquals(firstDue.plusMonths(1), items.get(1).getDueDate());
        assertEquals(firstDue.plusMonths(2), items.get(2).getDueDate());
    }

    // 6. Creditor rejection
    @Test
    void rejectPlan_validCreditor_releasesKeyAndBlocksPayments() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(14), null
        );

        InstallmentPlan rejected = installmentPlanService.rejectPlan(GROUP, plan.getId(), "Mufliha", "Too small per month");

        assertEquals(InstallmentPlanStatus.REJECTED, rejected.getStatus());
        assertNull(rejected.getActivePlanKey());
        assertTrue(installmentPlanService.getScheduleForPlan(plan.getId()).isEmpty());

        // Debtor cannot approve/re-approve a rejected plan
        assertThrows(IllegalStateException.class, () ->
                installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "Trying again"));
    }

    // 7. Unauthorized approval / rejection (including debtor self-approval and third-party user)
    @Test
    void approveOrReject_debtorOrThirdParty_rejected() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(14), null
        );

        assertThrows(SecurityException.class, () ->
                installmentPlanService.approvePlan(GROUP, plan.getId(), "Afifa", "Self-approve"));
        assertThrows(SecurityException.class, () ->
                installmentPlanService.approvePlan(GROUP, plan.getId(), "Musarrat", "Third party"));
        assertThrows(SecurityException.class, () ->
                installmentPlanService.rejectPlan(GROUP, plan.getId(), "Afifa", "Self-reject"));
        assertThrows(SecurityException.class, () ->
                installmentPlanService.rejectPlan(GROUP, plan.getId(), "Sayma", "Third party"));
    }

    // 10 & 11. Pending verification and rejected verification do NOT reduce outstanding balance
    @Test
    void pendingAndRejectedVerifications_doNotReduceBalance() throws IOException {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(10), null
        );
        installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "OK");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        // Submit payment verification -> PENDING
        PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), first.getId(), "Afifa", null,
                LocalDate.now(), "bKash", "TRX-01", "Installment 1", png("inst1.png")
        );

        InstallmentScheduleItem afterSubmit = itemStore.get(first.getId());
        assertEquals(InstallmentItemStatus.PENDING_VERIFICATION, afterSubmit.getStatus());
        assertEquals(new BigDecimal("0.00"), afterSubmit.getPaidAmount());
        assertEquals(new BigDecimal("3000.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));

        // Reject verification -> reverted to PENDING, debt still 3000.00
        verificationService.rejectPayment(pv.getId(), "Mufliha", "Receipt cropped");

        InstallmentScheduleItem afterReject = itemStore.get(first.getId());
        assertEquals(InstallmentItemStatus.PENDING, afterReject.getStatus());
        assertEquals(new BigDecimal("0.00"), afterReject.getPaidAmount());
        assertEquals(new BigDecimal("3000.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));
    }

    // 12 & 13. Confirmed verification updates installment once; duplicate confirmation cannot settle twice
    @Test
    void confirmedVerification_updatesInstallmentOnce_andDuplicateCannotSettleTwice() throws IOException {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(10), null
        );
        installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "OK");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), first.getId(), "Afifa", null,
                LocalDate.now(), "bKash", "TRX-100", null, png("ok.png")
        );

        PaymentVerification confirmed = verificationService.confirmPayment(pv.getId(), "Mufliha");

        InstallmentScheduleItem updated = itemStore.get(first.getId());
        assertEquals(InstallmentItemStatus.PAID, updated.getStatus());
        assertEquals(new BigDecimal("1000.00"), updated.getPaidAmount());
        assertEquals(confirmed.getLinkedSettlementId(), updated.getLinkedSettlementId());
        assertEquals(new BigDecimal("2000.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));
        assertEquals(1, settlementRepository.findByGroupIdOrderBySettledAtDesc(GROUP).size());

        // Attempting duplicate confirmation fails and leaves single settlement untouched
        assertThrows(IllegalStateException.class, () -> verificationService.confirmPayment(pv.getId(), "Mufliha"));

        // Attempting second payment submission against same PAID installment fails
        assertThrows(IllegalStateException.class, () ->
                installmentPlanService.submitInstallmentPayment(
                        GROUP, plan.getId(), first.getId(), "Afifa", null,
                        LocalDate.now(), "bKash", "TRX-101", null, png("dup.png")
                )
        );
        assertEquals(1, settlementRepository.findByGroupIdOrderBySettledAtDesc(GROUP).size());
    }

    // 14. Plan completion ONLY when authoritative debt reaches zero (not just when schedule items finish)
    @Test
    void planCompletion_requiresZeroAuthoritativeDebt_evenAfterScheduledCountMet() throws IOException {
        addApprovedDebt("Mufliha", "Afifa", 2000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(5), null
        );
        installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "OK");
        List<InstallmentScheduleItem> items = installmentPlanService.getScheduleForPlan(plan.getId());

        // Pay & confirm #1 (1000.00)
        PaymentVerification pv1 = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), items.get(0).getId(), "Afifa", null,
                LocalDate.now(), "bKash", "T1", null, png("p1.png")
        );
        verificationService.confirmPayment(pv1.getId(), "Mufliha");

        // Another approved expense adds 500.00 owed to Mufliha
        addApprovedDebt("Mufliha", "Afifa", 500.0);

        // Pay & confirm #2 (1000.00) -> all 2 scheduled items PAID, but 500.00 still owed!
        PaymentVerification pv2 = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), items.get(1).getId(), "Afifa", null,
                LocalDate.now(), "bKash", "T2", null, png("p2.png")
        );
        verificationService.confirmPayment(pv2.getId(), "Mufliha");

        InstallmentPlan midPlan = planStore.get(plan.getId());
        assertEquals(InstallmentPlanStatus.ACTIVE, midPlan.getStatus(),
                "Plan must NOT mark completed solely because all N scheduled installments are paid while debt > 0");
        assertEquals(new BigDecimal("500.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));

        // Pay remaining balance (500.00) and confirm -> now debt hits 0.00 -> COMPLETED
        PaymentVerification pv3 = installmentPlanService.submitRemainingBalancePayment(
                GROUP, plan.getId(), "Afifa", new BigDecimal("500.00"),
                LocalDate.now(), "bKash", "T3", "Final remaining", png("p3.png")
        );
        verificationService.confirmPayment(pv3.getId(), "Mufliha");

        InstallmentPlan finalPlan = planStore.get(plan.getId());
        assertEquals(InstallmentPlanStatus.COMPLETED, finalPlan.getStatus());
        assertNull(finalPlan.getActivePlanKey());
        assertNotNull(finalPlan.getCompletedAt());
    }

    // 15. Early full repayment handling
    @Test
    void earlyFullRepayment_completesPlanAndCancelsRemainingInstallments() throws IOException {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(5), null
        );
        installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "OK");
        List<InstallmentScheduleItem> items = installmentPlanService.getScheduleForPlan(plan.getId());

        // Pay #1 normally (1000)
        PaymentVerification pv1 = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), items.get(0).getId(), "Afifa", null,
                LocalDate.now(), "bKash", "E1", null, png("e1.png")
        );
        verificationService.confirmPayment(pv1.getId(), "Mufliha");

        // Pay full remaining 2000 early on #2
        PaymentVerification pvEarly = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), items.get(1).getId(), "Afifa", new BigDecimal("2000.00"),
                LocalDate.now(), "Bank Transfer", "EARLY-FULL", "Early payoff", png("e2.png")
        );
        verificationService.confirmPayment(pvEarly.getId(), "Mufliha");

        InstallmentPlan completed = planStore.get(plan.getId());
        assertEquals(InstallmentPlanStatus.COMPLETED, completed.getStatus());
        assertNull(completed.getActivePlanKey());
        assertEquals(InstallmentItemStatus.PAID, itemStore.get(items.get(1).getId()).getStatus());
        assertEquals(InstallmentItemStatus.CANCELLED, itemStore.get(items.get(2).getId()).getStatus());
        assertEquals(new BigDecimal("0.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));
    }

    // 16. Duplicate/concurrent active plan prevention, constraint violation translation, and cross-group isolation
    @Test
    void duplicateActivePlanAndCrossGroupAccess_rejected() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan first = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );

        // Duplicate request with different whitespace/casing rejected
        assertThrows(IllegalStateException.class, () ->
                installmentPlanService.requestPlan(
                        " group_01 ", " afifa ", " afifa ", " MUFLIHA ",
                        new BigDecimal("500.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
                )
        );

        // Cross-group access rejected
        assertThrows(SecurityException.class, () ->
                installmentPlanService.getPlanForGroup("group_99", first.getId(), "Afifa"));

        // DB unique constraint translation if race occurred past pre-check
        when(planRepository.existsByActivePlanKey(anyString())).thenReturn(false);
        when(planRepository.existsActivePlanNormalized(any(), any(), any(), anyCollection())).thenReturn(false);
        when(planRepository.saveAndFlush(any(InstallmentPlan.class))).thenThrow(
                new DataIntegrityViolationException("duplicate key",
                        new ConstraintViolationException("duplicate", new SQLException("duplicate", "23505"),
                                InstallmentPlan.ACTIVE_PLAN_CONSTRAINT))
        );

        addApprovedDebt("Musarrat", "Sayma", 1000.0);
        assertThrows(IllegalStateException.class, () ->
                installmentPlanService.requestPlan(
                        GROUP, "Sayma", "Sayma", "Musarrat",
                        new BigDecimal("500.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
                )
        );
    }

    @Test
    void cancelPlan_pendingApproval_releasesKeyCleanly() {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );

        InstallmentPlan cancelled = installmentPlanService.cancelPlan(GROUP, plan.getId(), "Afifa", "Changed mind");
        assertEquals(InstallmentPlanStatus.CANCELLED, cancelled.getStatus());
        assertNull(cancelled.getActivePlanKey());

        InstallmentPlanResponseDTO dto = installmentPlanService.toPlanDto(cancelled, "Afifa");
        assertFalse(dto.isCanApprove());
        assertFalse(dto.isCanCancel());
    }

    @Test
    void disputedVerification_keepsBalanceUnchanged_untilAdminConfirmation() throws IOException {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );
        installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "OK");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), first.getId(), "Afifa", null,
                LocalDate.now(), "bKash", "D1", null, png("dispute.png")
        );
        verificationService.rejectPayment(pv.getId(), "Mufliha", "Check failed");
        assertEquals(InstallmentItemStatus.PENDING, itemStore.get(first.getId()).getStatus());

        // Debtor disputes -> back to PENDING_VERIFICATION, balance still 3000.00
        verificationService.disputeRejection(pv.getId(), "Afifa", "Have bank SMS");
        assertEquals(InstallmentItemStatus.PENDING_VERIFICATION, itemStore.get(first.getId()).getStatus());
        assertEquals(new BigDecimal("0.00"), itemStore.get(first.getId()).getPaidAmount());
        assertEquals(new BigDecimal("3000.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));

        // Admin confirms dispute -> installment marked PAID and debt drops to 2000.00
        verificationService.adminResolve(pv.getId(), "Afifa", "CONFIRM", "Verified TrxID");
        assertEquals(InstallmentItemStatus.PAID, itemStore.get(first.getId()).getStatus());
        assertEquals(new BigDecimal("1000.00"), itemStore.get(first.getId()).getPaidAmount());
        assertEquals(new BigDecimal("2000.00"), installmentPlanService.resolveOutstandingDebt(GROUP, "Afifa", "Mufliha"));
    }

    @Test
    void onVerificationConfirmed_alreadyPaidInstallment_throwsAndBlocksDuplicateSettlement() throws IOException {
        addApprovedDebt("Mufliha", "Afifa", 3000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                GROUP, "Afifa", "Afifa", "Mufliha",
                new BigDecimal("1000.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );
        installmentPlanService.approvePlan(GROUP, plan.getId(), "Mufliha", "OK");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        PaymentVerification pv1 = installmentPlanService.submitInstallmentPayment(
                GROUP, plan.getId(), first.getId(), "Afifa", null,
                LocalDate.now(), "bKash", "S1", null, png("s1.png")
        );
        verificationService.confirmPayment(pv1.getId(), "Mufliha");

        PaymentVerification rogueSecond = new PaymentVerification();
        rogueSecond.setId(999L);
        rogueSecond.setGroupId(GROUP);
        rogueSecond.setFromUserId("Afifa");
        rogueSecond.setToUserId("Mufliha");
        rogueSecond.setAmount(new BigDecimal("1000.00"));
        rogueSecond.setStatus(VerificationStatus.CONFIRMED);
        rogueSecond.setInstallmentItemId(first.getId());
        rogueSecond.setLinkedSettlementId(888L);

        assertThrows(IllegalStateException.class, () -> installmentPlanService.onVerificationConfirmed(rogueSecond));
    }

    // --- In-memory stubbing helpers ---

    private void wireVerificationRepository() {
        AtomicLong seq = new AtomicLong(1);
        when(verificationRepository.saveAndFlush(any(PaymentVerification.class))).thenAnswer(inv -> {
            PaymentVerification pv = inv.getArgument(0);
            if (pv.getId() == null) pv.setId(seq.getAndIncrement());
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
}
