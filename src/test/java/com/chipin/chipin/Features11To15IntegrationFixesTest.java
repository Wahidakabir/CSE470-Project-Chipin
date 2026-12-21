package com.chipin.chipin;

import com.chipin.chipin.controller.BudgetApiController;
import com.chipin.chipin.controller.BudgetController;
import com.chipin.chipin.controller.BudgetExpenseApiController;
import com.chipin.chipin.controller.CurrentUserAdvice;
import com.chipin.chipin.controller.DebtReminderApiController;
import com.chipin.chipin.controller.DebtReminderController;
import com.chipin.chipin.controller.InstallmentPlanApiController;
import com.chipin.chipin.controller.InstallmentPlanController;
import com.chipin.chipin.controller.PaymentVerificationApiController;
import com.chipin.chipin.controller.PaymentVerificationController;
import com.chipin.chipin.controller.SavingsGoalApiController;
import com.chipin.chipin.controller.SavingsGoalController;
import com.chipin.chipin.dto.GoalResponseDTO;
import com.chipin.chipin.model.*;
import com.chipin.chipin.repository.*;
import com.chipin.chipin.service.*;
import com.chipin.chipin.support.InMemoryRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class Features11To15IntegrationFixesTest {

    private static final String REAL_GROUP_A = "grp_team_alpha_1";
    private static final String REAL_GROUP_B = "grp_team_beta_2";
    private static final byte[] VALID_PNG = new byte[]{
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x00
    };

    private ExpenseRepository expenseRepository;
    private DebtSettlementRepository settlementRepository;
    private DebtSimplificationService debtService;
    private PaymentVerificationRepository verificationRepository;
    private InstallmentPlanRepository planRepository;
    private InstallmentScheduleItemRepository itemRepository;
    private DebtDueDateRepository dueDateRepository;
    private DebtReminderRepository reminderRepository;
    private AppGroupRepository appGroupRepository;
    private AppUserRepository appUserRepository;
    private GroupService groupService;
    private VerificationAuthorizationService authService;
    private PaymentVerificationService verificationService;
    private InstallmentPlanService installmentPlanService;
    private DebtReminderService reminderService;
    private BillWorkspaceService workspaceService;
    private CurrentUserAdvice userAdvice;

    private final Map<Long, PaymentVerification> verificationStore = new LinkedHashMap<>();
    private final Map<Long, InstallmentPlan> planStore = new LinkedHashMap<>();
    private final Map<Long, InstallmentScheduleItem> itemStore = new LinkedHashMap<>();
    private final Map<Long, DebtDueDate> dueDateStore = new LinkedHashMap<>();
    private final Map<Long, DebtReminder> reminderStore = new LinkedHashMap<>();
    private final Map<String, AppGroup> groupStore = new LinkedHashMap<>();
    private final Map<Long, List<AppGroupMember>> groupMembersStore = new LinkedHashMap<>();
    private final List<Path> uploadedFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        verificationStore.clear();
        planStore.clear();
        itemStore.clear();
        dueDateStore.clear();
        reminderStore.clear();
        groupStore.clear();
        groupMembersStore.clear();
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
        appGroupRepository = mock(AppGroupRepository.class);
        appUserRepository = mock(AppUserRepository.class);
        groupService = mock(GroupService.class);

        wireRepositories();
        seedRealGroup(10L, REAL_GROUP_A, "Team Alpha", "alice", List.of(
                member(10L, "alice", "Alice"),
                member(10L, "bob", "Bob")
        ));
        seedRealGroup(20L, REAL_GROUP_B, "Team Beta", "carol", List.of(
                member(20L, "carol", "Carol"),
                member(20L, "dave", "Dave")
        ));

        debtService = new DebtSimplificationService(expenseRepository, settlementRepository, roundUpService, verificationRepository);
        authService = new VerificationAuthorizationService("Afifa");
        userAdvice = new CurrentUserAdvice();
        workspaceService = new BillWorkspaceService(groupService, List.of("Afifa", "Mufliha", "Musarrat", "Sayma"));

        AtomicReference<List<PaymentVerificationLifecycleListener>> listenersRef = new AtomicReference<>(List.of());
        PaymentVerificationLifecycleListener fanout = new PaymentVerificationLifecycleListener() {
            @Override
            public void onVerificationConfirmed(PaymentVerification v) {
                for (PaymentVerificationLifecycleListener l : listenersRef.get()) l.onVerificationConfirmed(v);
            }
            @Override
            public void onVerificationRejected(PaymentVerification v) {
                for (PaymentVerificationLifecycleListener l : listenersRef.get()) l.onVerificationRejected(v);
            }
            @Override
            public void onVerificationDisputed(PaymentVerification v) {
                for (PaymentVerificationLifecycleListener l : listenersRef.get()) l.onVerificationDisputed(v);
            }
        };

        verificationService = new PaymentVerificationService(verificationRepository, debtService, authService, fanout);
        verificationService.setGroupService(groupService);

        installmentPlanService = new InstallmentPlanService(
                planRepository, itemRepository, verificationRepository, debtService, verificationService, authService,
                mock(TrustService.class), mock(AccountStatusService.class));
        installmentPlanService.setGroupSupport(groupService, appUserRepository);

        reminderService = new DebtReminderService(
                dueDateRepository, reminderRepository, debtService, planRepository, itemRepository, authService);
        reminderService.setGroupSupport(groupService, appGroupRepository, appUserRepository);

        listenersRef.set(List.of(installmentPlanService, reminderService));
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

    // --- Feature 13: Unsupported partial payment rejection + early full repayment + reject restores PENDING ---

    @Test
    void installment_unsupportedPartialPayment_rejected_withoutChangingStatusOrDebt() {
        addApprovedDebt("group_01", "Mufliha", "Afifa", 1000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                "group_01", "Afifa", "Afifa", "Mufliha",
                new BigDecimal("500.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );
        installmentPlanService.approvePlan("group_01", plan.getId(), "Mufliha", "Approved");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                installmentPlanService.submitInstallmentPayment(
                        "group_01", plan.getId(), first.getId(), "Afifa",
                        new BigDecimal("100.00"), LocalDate.now(), "bKash", "TRX-PARTIAL", null, png("p.png")
                )
        );
        assertTrue(ex.getMessage().contains("Unsupported partial payment"));
        assertTrue(ex.getMessage().contains("500.00"));
        assertEquals(InstallmentItemStatus.PENDING, itemStore.get(first.getId()).getStatus());
        assertEquals(BigDecimal.ZERO.setScale(2), itemStore.get(first.getId()).getPaidAmount());
        assertEquals(new BigDecimal("1000.00"), installmentPlanService.resolveOutstandingDebt("group_01", "Afifa", "Mufliha"));
        assertTrue(verificationStore.isEmpty());
    }

    @Test
    void installment_unsupportedMidAmountBetweenScheduledAndFull_rejected() {
        addApprovedDebt("group_01", "Mufliha", "Afifa", 1000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                "group_01", "Afifa", "Afifa", "Mufliha",
                new BigDecimal("500.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );
        installmentPlanService.approvePlan("group_01", plan.getId(), "Mufliha", "Approved");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        assertThrows(IllegalArgumentException.class, () ->
                installmentPlanService.submitInstallmentPayment(
                        "group_01", plan.getId(), first.getId(), "Afifa",
                        new BigDecimal("700.00"), LocalDate.now(), "bKash", "TRX-MID", null, png("mid.png")
                )
        );
        assertEquals(InstallmentItemStatus.PENDING, itemStore.get(first.getId()).getStatus());
    }

    @Test
    void installment_earlyFullRepayment_and_rejectedClaimLifecycle_workCorrectly() throws IOException {
        addApprovedDebt("group_01", "Mufliha", "Afifa", 1000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                "group_01", "Afifa", "Afifa", "Mufliha",
                new BigDecimal("500.00"), InstallmentFrequency.WEEKLY, LocalDate.now().plusDays(7), null
        );
        installmentPlanService.approvePlan("group_01", plan.getId(), "Mufliha", "Approved");
        List<InstallmentScheduleItem> items = installmentPlanService.getScheduleForPlan(plan.getId());

        // Submit valid scheduled payment, then reject -> restores PENDING
        PaymentVerification rejClaim = installmentPlanService.submitInstallmentPayment(
                "group_01", plan.getId(), items.get(0).getId(), "Afifa",
                new BigDecimal("500.00"), LocalDate.now(), "bKash", "TRX-R1", null, png("r1.png")
        );
        assertEquals(InstallmentItemStatus.PENDING_VERIFICATION, itemStore.get(items.get(0).getId()).getStatus());
        verificationService.rejectPayment(rejClaim.getId(), "Mufliha", "Not received");
        assertEquals(InstallmentItemStatus.PENDING, itemStore.get(items.get(0).getId()).getStatus());
        assertEquals(new BigDecimal("1000.00"), installmentPlanService.resolveOutstandingDebt("group_01", "Afifa", "Mufliha"));

        // Early full repayment (1000.00) -> accepted, verified once, plan COMPLETED
        PaymentVerification fullClaim = installmentPlanService.submitInstallmentPayment(
                "group_01", plan.getId(), items.get(0).getId(), "Afifa",
                new BigDecimal("1000.00"), LocalDate.now(), "Bank Transfer", "TRX-FULL", null, png("full.png")
        );
        verificationService.confirmPayment(fullClaim.getId(), "Mufliha");

        assertEquals(InstallmentPlanStatus.COMPLETED, planStore.get(plan.getId()).getStatus());
        assertEquals(InstallmentItemStatus.PAID, itemStore.get(items.get(0).getId()).getStatus());
        assertEquals(InstallmentItemStatus.CANCELLED, itemStore.get(items.get(1).getId()).getStatus());
        assertEquals(new BigDecimal("0.00"), installmentPlanService.resolveOutstandingDebt("group_01", "Afifa", "Mufliha"));
        assertThrows(IllegalStateException.class, () -> verificationService.confirmPayment(fullClaim.getId(), "Mufliha"));
        assertEquals(1, settlementRepository.findByGroupIdOrderBySettledAtDesc("group_01").size());
    }

    @Test
    void installment_onVerificationConfirmed_rejectsUnderpaidLegacyClaim() {
        addApprovedDebt("group_01", "Mufliha", "Afifa", 1000.0);
        InstallmentPlan plan = installmentPlanService.requestPlan(
                "group_01", "Afifa", "Afifa", "Mufliha",
                new BigDecimal("500.00"), InstallmentFrequency.MONTHLY, LocalDate.now().plusDays(7), null
        );
        installmentPlanService.approvePlan("group_01", plan.getId(), "Mufliha", "OK");
        InstallmentScheduleItem first = installmentPlanService.getScheduleForPlan(plan.getId()).get(0);

        // Simulate ledger already reduced by 100.00 and a legacy underpaid claim arriving for confirmation
        debtService.recordPayment("group_01", "Afifa", "Mufliha", new BigDecimal("100.00"), "Mufliha");
        PaymentVerification underpaid = new PaymentVerification();
        underpaid.setId(555L);
        underpaid.setGroupId("group_01");
        underpaid.setFromUserId("Afifa");
        underpaid.setToUserId("Mufliha");
        underpaid.setAmount(new BigDecimal("100.00"));
        underpaid.setStatus(VerificationStatus.CONFIRMED);
        underpaid.setInstallmentItemId(first.getId());
        underpaid.setLinkedSettlementId(777L);

        assertThrows(IllegalStateException.class, () -> installmentPlanService.onVerificationConfirmed(underpaid));
        assertEquals(InstallmentItemStatus.PENDING, itemStore.get(first.getId()).getStatus());
    }

    // --- Feature 14: Multi-group dynamic reminders + auth + idempotency + settled suppression ---

    @Test
    void reminders_multiGroupScheduling_idempotency_and_settledSuppression() {
        LocalDate baseDate = LocalDate.of(2026, 7, 1);
        LocalDate dueDate = baseDate.plusDays(4);

        // Debt in demo group (group_01) and real group A (grp_team_alpha_1)
        addApprovedDebt("group_01", "Afifa", "Mufliha", 500.0);
        addApprovedDebt(REAL_GROUP_A, "Alice", "Bob", 800.0);

        // Real group member authorized; outsider and demo admin blocked from real group A
        reminderService.assignDueDate(REAL_GROUP_A, "Alice", "Bob", "Alice", dueDate, baseDate, "Team split");
        assertThrows(SecurityException.class, () ->
                reminderService.getOverdueDashboard(REAL_GROUP_A, "Carol", baseDate));
        assertThrows(SecurityException.class, () ->
                reminderService.getOverdueDashboard(REAL_GROUP_A, "Afifa", baseDate));

        // Unknown group still blocked
        assertThrows(SecurityException.class, () ->
                reminderService.getOverdueDashboard("group_99", "Afifa", baseDate));

        // Batch scheduler processes ALL groups dynamically without HTTP session
        reminderService.assignDueDate("group_01", "Afifa", "Mufliha", "Afifa", dueDate, baseDate, "Demo split");
        LocalDate dueSoon = dueDate.minusDays(2);
        List<DebtReminder> firstRun = reminderService.processAllTrackedGroups(dueSoon);
        assertEquals(2, firstRun.size());
        assertTrue(firstRun.stream().anyMatch(r -> "group_01".equals(r.getGroupId())));
        assertTrue(firstRun.stream().anyMatch(r -> REAL_GROUP_A.equals(r.getGroupId())));

        // Repeated scan creates ZERO duplicates
        assertTrue(reminderService.processAllTrackedGroups(dueSoon).isEmpty());

        // Settle real group A debt completely -> stops generating future overdue reminders
        debtService.recordPayment(REAL_GROUP_A, "Bob", "Alice", new BigDecimal("800.00"), "Alice");
        LocalDate overdueDay = dueDate.plusDays(2);
        List<DebtReminder> afterSettle = reminderService.processAllTrackedGroups(overdueDay);
        assertEquals(1, afterSettle.size());
        assertEquals("group_01", afterSettle.get(0).getGroupId());
        assertTrue(reminderService.processReminders(REAL_GROUP_A, overdueDay).isEmpty());
    }

    // --- Feature 12: Real group payment authorization & evidence isolation ---

    @Test
    void paymentVerification_realGroup_blocksDemoAdminFromOtherGroupsEvidenceAndAdminResolve() throws IOException {
        addApprovedDebt(REAL_GROUP_A, "Alice", "Bob", 600.0);

        PaymentVerification pv = verificationService.createVerificationRequest(
                REAL_GROUP_A, "Bob", "Alice", new BigDecimal("300.00"),
                LocalDate.now(), "bKash", "TRX-ALPHA-1", null, png("alpha.png")
        );
        // Only creditor Alice can confirm; Bob or Carol cannot
        assertThrows(IllegalStateException.class, () -> verificationService.confirmPayment(pv.getId(), "Bob"));
        assertThrows(IllegalStateException.class, () -> verificationService.confirmPayment(pv.getId(), "Carol"));

        // Demo admin Afifa is NOT in REAL_GROUP_A -> cannot view evidence
        assertThrows(SecurityException.class, () -> verificationService.loadEvidenceResource(pv.getId(), "Afifa"));

        // Reject then dispute -> Afifa still cannot admin-resolve REAL_GROUP_A
        verificationService.rejectPayment(pv.getId(), "Alice", "Blur");
        verificationService.disputeRejection(pv.getId(), "Bob", "Clear photo");
        assertThrows(SecurityException.class, () ->
                verificationService.adminResolve(pv.getId(), "Afifa", "CONFIRM", "Demo admin override"));

        // Actual owner Alice CAN resolve
        PaymentVerification resolved = verificationService.adminResolve(pv.getId(), "Alice", "CONFIRM", "Verified");
        assertEquals(VerificationStatus.RESOLVED_CONFIRMED, resolved.getStatus());
        assertEquals(1, settlementRepository.findByGroupIdOrderBySettledAtDesc(REAL_GROUP_A).size());
    }

    // --- Feature 11: Budget cross-group isolation & dynamic session/workspace ---

    @Test
    void budgetControllers_enforceWorkspaceIsolationAndAuthenticatedCreator() throws Exception {
        BudgetService budgetService = mock(BudgetService.class);
        BudgetExpenseService budgetExpenseService = mock(BudgetExpenseService.class);

        GroupBudget groupABudget = new GroupBudget(
                REAL_GROUP_A, "Alice", "Alpha Budget",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), new BigDecimal("5000.00")
        );
        groupABudget.setId(1L);
        groupABudget.setStatus(BudgetStatus.ACTIVE);

        GroupBudget groupBBudget = new GroupBudget(
                REAL_GROUP_B, "Carol", "Beta Budget",
                LocalDate.of(2026, 7, 1), LocalDate.of(2026, 7, 31), new BigDecimal("3000.00")
        );
        groupBBudget.setId(2L);
        groupBBudget.setStatus(BudgetStatus.ACTIVE);

        when(budgetService.getBudgetById(1L)).thenReturn(groupABudget);
        when(budgetService.getBudgetById(2L)).thenReturn(groupBBudget);
        when(budgetService.getBudgetsByGroupIdOrdered(REAL_GROUP_A)).thenReturn(List.of(groupABudget));
        when(budgetService.getBudgetsByGroupIdOrdered(REAL_GROUP_B)).thenReturn(List.of(groupBBudget));
        when(budgetService.calculateTotalAllocatedAmount(anyLong())).thenReturn(BigDecimal.ZERO);
        when(budgetService.calculateUnallocatedAmount(anyLong())).thenReturn(new BigDecimal("5000.00"));
        when(budgetExpenseService.calculateTotalBudgetSpending(anyLong())).thenReturn(BigDecimal.ZERO);
        when(budgetExpenseService.calculateRemainingBudgetAmount(anyLong())).thenReturn(new BigDecimal("5000.00"));
        when(budgetExpenseService.isBudgetOverrun(anyLong())).thenReturn(false);
        when(budgetExpenseService.getBudgetOverrunAmount(anyLong())).thenReturn(BigDecimal.ZERO);
        when(budgetExpenseService.getCategorySpendingViews(anyLong())).thenReturn(List.of());
        when(budgetExpenseService.getExpensesByBudgetId(anyLong())).thenReturn(List.of());

        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new BudgetController(budgetService, budgetExpenseService, workspaceService, userAdvice),
                new BudgetApiController(budgetService, budgetExpenseService, workspaceService, userAdvice),
                new BudgetExpenseApiController(budgetExpenseService, budgetService, workspaceService, userAdvice)
        ).setViewResolvers(new InternalResourceViewResolver("/templates/", ".html")).build();

        MockHttpSession aliceSession = sessionFor("alice", "Alice", REAL_GROUP_A, "Team Alpha");
        // Cross-group API read rejected with 403
        mvc.perform(get("/api/budgets/2").session(aliceSession))
                .andExpect(status().isForbidden());
        // Own-group API read succeeds
        mvc.perform(get("/api/budgets/1").session(aliceSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(REAL_GROUP_A));
        // MVC cross-group archive rejected with flash error
        mvc.perform(post("/budgets/2/archive").session(aliceSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("Access denied")));
        verify(budgetService, never()).archiveBudget(2L);
    }

    // --- Feature 15: Savings goals cross-group isolation & member/workspace binding ---

    @Test
    void savingsControllers_enforceWorkspaceIsolationAndMemberValidation() throws Exception {
        GoalService goalService = mock(GoalService.class);
        ContributionPlanService planService = mock(ContributionPlanService.class);
        ContributionService contributionService = mock(ContributionService.class);

        SavingsGoal groupBGoal = new SavingsGoal(
                REAL_GROUP_B, "Carol", "Beta Trip", "Secret",
                new BigDecimal("10000.00"), LocalDate.now().plusMonths(2)
        );
        groupBGoal.setId(50L);

        when(goalService.getGoalEntityById(50L)).thenReturn(groupBGoal);
        when(goalService.getGoalsByGroupId(REAL_GROUP_A)).thenReturn(List.of());

        SavingsGoal groupAGoal = new SavingsGoal(
                REAL_GROUP_A, "Alice", "Alpha Goal", "Shared",
                new BigDecimal("4000.00"), LocalDate.now().plusMonths(2)
        );
        groupAGoal.setId(60L);
        when(goalService.getGoalEntityById(60L)).thenReturn(groupAGoal);

        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new SavingsGoalController(goalService, planService, contributionService, workspaceService, userAdvice),
                new SavingsGoalApiController(goalService, planService, contributionService, workspaceService, userAdvice)
        ).setViewResolvers(new InternalResourceViewResolver("/templates/", ".html")).build();

        MockHttpSession aliceSession = sessionFor("alice", "Alice", REAL_GROUP_A, "Team Alpha");
        // Cross-group goal API read rejected with 403
        mvc.perform(get("/api/savings-goals/50").session(aliceSession))
                .andExpect(status().isForbidden());
        // Cross-group contribution rejected
        mvc.perform(post("/savings/contributions/record")
                        .param("goalId", "50")
                        .param("memberId", "Alice")
                        .param("amount", "500.00")
                        .session(aliceSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("Access denied")));
        verify(contributionService, never()).recordContribution(eq(50L), anyString(), anyString(), any(), any());

        // Non-member contributor rejected on own group goal
        mvc.perform(post("/savings/contributions/record")
                        .param("goalId", "60")
                        .param("memberId", "Carol")
                        .param("amount", "500.00")
                        .session(aliceSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("active group")));
        verify(contributionService, never()).recordContribution(eq(60L), eq("Carol"), anyString(), any(), any());

        // Real group member contribution succeeds on own group goal
        mvc.perform(post("/savings/contributions/record")
                        .param("goalId", "60")
                        .param("memberId", "Bob")
                        .param("amount", "500.00")
                        .session(aliceSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMessage", containsString("Bob")));
        verify(contributionService).recordContribution(60L, "Bob", "Bob", new BigDecimal("500.00"), null);
    }

    // --- Group switching via session changes data scope on controllers ---

    @Test
    void controllers_groupSwitchingInSession_changesActiveWorkspaceImmediately() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(
                new DebtReminderController(reminderService, workspaceService, userAdvice),
                new DebtReminderApiController(reminderService, workspaceService, userAdvice),
                new InstallmentPlanController(installmentPlanService, debtService, verificationService, workspaceService, userAdvice),
                new InstallmentPlanApiController(installmentPlanService, workspaceService, userAdvice),
                new PaymentVerificationController(verificationService, debtService, authService, userAdvice, workspaceService, groupService),
                new PaymentVerificationApiController(verificationService, authService, workspaceService, userAdvice)
        ).setViewResolvers(new InternalResourceViewResolver("/templates/", ".html")).build();

        addApprovedDebt(REAL_GROUP_A, "Alice", "Bob", 400.0);
        addApprovedDebt(REAL_GROUP_B, "Carol", "Dave", 900.0);

        MockHttpSession aliceInAlpha = sessionFor("alice", "Alice", REAL_GROUP_A, "Team Alpha");
        mvc.perform(get("/api/reminders/dashboard").session(aliceInAlpha))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupId").value(REAL_GROUP_A));

        // Cross-group query param rejected
        mvc.perform(get("/api/reminders/dashboard").param("groupId", REAL_GROUP_B).session(aliceInAlpha))
                .andExpect(status().isForbidden());
        // Cross-group installment API query rejected
        mvc.perform(get("/api/installments").param("groupId", REAL_GROUP_B).session(aliceInAlpha))
                .andExpect(status().isForbidden());
        // Spoofed currentUser rejected
        mvc.perform(get("/api/installments").param("currentUser", "Bob").session(aliceInAlpha))
                .andExpect(status().isForbidden());
        // Real group member list populated dynamically on verifications page
        mvc.perform(get("/verifications").session(aliceInAlpha))
                .andExpect(status().isOk())
                .andExpect(model().attribute("members", List.of("Alice", "Bob")));
    }

    // --- Helpers ---

    private MockHttpSession sessionFor(String username, String displayName, String groupId, String groupName) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUserAdvice.SESSION_USERNAME, username);
        session.setAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME, displayName);
        session.setAttribute(CurrentUserAdvice.SESSION_GROUP_ID, groupId);
        session.setAttribute(CurrentUserAdvice.SESSION_GROUP_NAME, groupName);
        return session;
    }

    private void seedRealGroup(Long id, String key, String name, String owner, List<AppGroupMember> members) {
        AppGroup g = new AppGroup();
        g.setId(id);
        g.setWorkspaceKey(key);
        g.setName(name);
        g.setOwnerUsername(owner);
        groupStore.put(key, g);
        groupMembersStore.put(id, members);
    }

    private AppGroupMember member(Long groupId, String username, String displayName) {
        AppGroupMember m = new AppGroupMember();
        m.setGroupId(groupId);
        m.setMemberUsername(username);
        m.setMemberDisplayName(displayName);
        m.setMemberGmail(username + "@example.com");
        return m;
    }

    private void addApprovedDebt(String groupId, String creditor, String debtor, double amount) {
        Expense e = new Expense();
        e.setGroupId(groupId);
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

    private void wireRepositories() {
        when(appGroupRepository.findAll()).thenAnswer(inv -> new ArrayList<>(groupStore.values()));
        when(groupService.findByWorkspaceKey(anyString())).thenAnswer(inv ->
                Optional.ofNullable(groupStore.get((String) inv.getArgument(0))));
        when(groupService.getMembers(anyLong())).thenAnswer(inv ->
                groupMembersStore.getOrDefault((Long) inv.getArgument(0), List.of()));

        AtomicLong pvSeq = new AtomicLong(1);
        when(verificationRepository.saveAndFlush(any(PaymentVerification.class))).thenAnswer(inv -> {
            PaymentVerification pv = inv.getArgument(0);
            if (pv.getId() == null) pv.setId(pvSeq.getAndIncrement());
            verificationStore.put(pv.getId(), pv);
            if (pv.getStoredFileName() != null) {
                uploadedFiles.add(Paths.get("uploads", "payment_evidence", pv.getStoredFileName()));
            }
            return pv;
        });
        when(verificationRepository.save(any(PaymentVerification.class))).thenAnswer(inv -> {
            PaymentVerification pv = inv.getArgument(0);
            if (pv.getId() == null) pv.setId(pvSeq.getAndIncrement());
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

        AtomicLong planSeq = new AtomicLong(1);
        when(planRepository.saveAndFlush(any())).thenAnswer(inv -> {
            InstallmentPlan p = inv.getArgument(0);
            if (p.getId() == null) p.setId(planSeq.getAndIncrement());
            planStore.put(p.getId(), p);
            return p;
        });
        when(planRepository.save(any())).thenAnswer(inv -> {
            InstallmentPlan p = inv.getArgument(0);
            if (p.getId() == null) p.setId(planSeq.getAndIncrement());
            planStore.put(p.getId(), p);
            return p;
        });
        when(planRepository.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(planStore.get((Long) inv.getArgument(0))));
        when(planRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(planStore.get((Long) inv.getArgument(0))));
        when(planRepository.existsByActivePlanKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return planStore.values().stream().anyMatch(p -> key.equals(p.getActivePlanKey()));
        });
        when(planRepository.findByActivePlanKey(anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(0);
            return planStore.values().stream().filter(p -> key.equals(p.getActivePlanKey())).findFirst();
        });
        when(planRepository.findByGroupIdAndStatus(anyString(), any())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            InstallmentPlanStatus st = inv.getArgument(1);
            return planStore.values().stream().filter(p -> g.equals(p.getGroupId()) && st == p.getStatus()).toList();
        });
        when(planRepository.findByStatus(any())).thenAnswer(inv -> {
            InstallmentPlanStatus st = inv.getArgument(0);
            return planStore.values().stream().filter(p -> st == p.getStatus()).toList();
        });
        when(planRepository.findByGroupIdOrderByCreatedAtDesc(anyString())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            return planStore.values().stream().filter(p -> g.equals(p.getGroupId())).toList();
        });

        AtomicLong itemSeq = new AtomicLong(1);
        when(itemRepository.save(any())).thenAnswer(inv -> {
            InstallmentScheduleItem i = inv.getArgument(0);
            if (i.getId() == null) i.setId(itemSeq.getAndIncrement());
            itemStore.put(i.getId(), i);
            return i;
        });
        when(itemRepository.saveAndFlush(any())).thenAnswer(inv -> {
            InstallmentScheduleItem i = inv.getArgument(0);
            if (i.getId() == null) i.setId(itemSeq.getAndIncrement());
            itemStore.put(i.getId(), i);
            return i;
        });
        when(itemRepository.saveAll(anyIterable())).thenAnswer(inv -> {
            List<InstallmentScheduleItem> out = new ArrayList<>();
            for (Object o : (Iterable<?>) inv.getArgument(0)) {
                InstallmentScheduleItem i = (InstallmentScheduleItem) o;
                if (i.getId() == null) i.setId(itemSeq.getAndIncrement());
                itemStore.put(i.getId(), i);
                out.add(i);
            }
            return out;
        });
        when(itemRepository.findByIdForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(itemStore.get((Long) inv.getArgument(0))));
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

        AtomicLong dueSeq = new AtomicLong(1);
        when(dueDateRepository.save(any())).thenAnswer(inv -> {
            DebtDueDate d = inv.getArgument(0);
            if (d.getId() == null) d.setId(dueSeq.getAndIncrement());
            dueDateStore.put(d.getId(), d);
            return d;
        });
        when(dueDateRepository.saveAndFlush(any())).thenAnswer(inv -> {
            DebtDueDate d = inv.getArgument(0);
            if (d.getId() == null) d.setId(dueSeq.getAndIncrement());
            dueDateStore.put(d.getId(), d);
            return d;
        });
        when(dueDateRepository.findByActivePairKey(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            return dueDateStore.values().stream().filter(d -> k.equals(d.getActivePairKey())).findFirst();
        });
        when(dueDateRepository.findByGroupIdAndStatusOrderByDueDateAsc(anyString(), any())).thenAnswer(inv -> {
            String g = inv.getArgument(0);
            DueDateStatus st = inv.getArgument(1);
            return dueDateStore.values().stream().filter(d -> g.equals(d.getGroupId()) && st == d.getStatus()).toList();
        });
        when(dueDateRepository.findByStatus(any())).thenAnswer(inv -> {
            DueDateStatus st = inv.getArgument(0);
            return dueDateStore.values().stream().filter(d -> st == d.getStatus()).toList();
        });

        AtomicLong remSeq = new AtomicLong(1);
        when(reminderRepository.saveAndFlush(any())).thenAnswer(inv -> {
            DebtReminder r = inv.getArgument(0);
            if (r.getId() == null) r.setId(remSeq.getAndIncrement());
            reminderStore.put(r.getId(), r);
            return r;
        });
        when(reminderRepository.existsByIdempotencyKey(anyString())).thenAnswer(inv -> {
            String k = inv.getArgument(0);
            return reminderStore.values().stream().anyMatch(r -> k.equals(r.getIdempotencyKey()));
        });
        when(reminderRepository.findByTargetTypeAndTargetIdAndDueDateSnapshotOrderByCreatedAtDescIdDesc(any(), anyLong(), any()))
                .thenAnswer(inv -> {
                    ReminderTargetType tt = inv.getArgument(0);
                    Long tid = inv.getArgument(1);
                    LocalDate due = inv.getArgument(2);
                    return reminderStore.values().stream()
                            .filter(r -> tt == r.getTargetType() && Objects.equals(tid, r.getTargetId()) && Objects.equals(due, r.getDueDateSnapshot()))
                            .toList();
                });
    }
}
