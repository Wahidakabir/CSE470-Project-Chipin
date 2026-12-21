package com.chipin.chipin.service;

import com.chipin.chipin.dto.*;
import com.chipin.chipin.model.*;
import com.chipin.chipin.repository.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * Service implementing Feature 14: Smart Debt Reminder and Overdue Management.
 * Integrates authoritatively with:
 * - Feature 1 (DebtSimplificationService) for real outstanding debt balances and locking
 * - Feature 12 (PaymentVerificationService via PaymentVerificationLifecycleListener)
 * - Feature 13 (InstallmentPlan / InstallmentScheduleItem) without duplicating active installment reminders.
 */
@Service
public class DebtReminderService implements PaymentVerificationLifecycleListener {

    private static final Logger log = LoggerFactory.getLogger(DebtReminderService.class);

    private final DebtDueDateRepository dueDateRepository;
    private final DebtReminderRepository reminderRepository;
    private final DebtSimplificationService debtService;
    private final InstallmentPlanRepository installmentPlanRepository;
    private final InstallmentScheduleItemRepository installmentItemRepository;
    private final VerificationAuthorizationService authService;
    private final TransactionTemplate requiresNewTx;

    @Autowired(required = false)
    private GroupService groupService;

    @Autowired(required = false)
    private AppGroupRepository appGroupRepository;

    @Autowired(required = false)
    private AppUserRepository userRepository;

    public void setGroupSupport(GroupService groupService,
                                AppGroupRepository appGroupRepository,
                                AppUserRepository userRepository) {
        this.groupService = groupService;
        this.appGroupRepository = appGroupRepository;
        this.userRepository = userRepository;
    }

    private final String defaultGroupId;
    private final List<String> groupMembers;
    private final int defaultDueDays;
    private final int preDeadlineDays;
    private final int overdueRepeatDays;
    private final ZoneId zoneId;

    @Autowired
    public DebtReminderService(DebtDueDateRepository dueDateRepository,
                               DebtReminderRepository reminderRepository,
                               DebtSimplificationService debtService,
                               InstallmentPlanRepository installmentPlanRepository,
                               InstallmentScheduleItemRepository installmentItemRepository,
                               VerificationAuthorizationService authService,
                               @Autowired(required = false) PlatformTransactionManager transactionManager,
                               @Value("${chipin.group.default-id:group_01}") String defaultGroupId,
                               @Value("${chipin.group.members:Afifa,Mufliha,Musarrat,Sayma}") List<String> groupMembers,
                               @Value("${chipin.reminders.default-due-days:7}") int defaultDueDays,
                               @Value("${chipin.reminders.pre-deadline-days:3}") int preDeadlineDays,
                               @Value("${chipin.reminders.overdue-repeat-days:3}") int overdueRepeatDays,
                               @Value("${chipin.reminders.zone-id:Asia/Dhaka}") String zoneIdStr) {
        this.dueDateRepository = dueDateRepository;
        this.reminderRepository = reminderRepository;
        this.debtService = debtService;
        this.installmentPlanRepository = installmentPlanRepository;
        this.installmentItemRepository = installmentItemRepository;
        this.authService = authService;
        if (transactionManager != null) {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            this.requiresNewTx = template;
        } else {
            this.requiresNewTx = null;
        }
        this.defaultGroupId = (defaultGroupId != null && !defaultGroupId.isBlank()) ? defaultGroupId.trim() : "group_01";
        this.groupMembers = (groupMembers != null && !groupMembers.isEmpty())
                ? List.copyOf(groupMembers)
                : List.of("Afifa", "Mufliha", "Musarrat", "Sayma");
        this.defaultDueDays = Math.max(1, defaultDueDays);
        this.preDeadlineDays = Math.max(1, preDeadlineDays);
        this.overdueRepeatDays = Math.max(1, overdueRepeatDays);
        this.zoneId = (zoneIdStr != null && !zoneIdStr.isBlank()) ? ZoneId.of(zoneIdStr.trim()) : ZoneId.systemDefault();
    }

    public DebtReminderService(DebtDueDateRepository dueDateRepository,
                               DebtReminderRepository reminderRepository,
                               DebtSimplificationService debtService,
                               InstallmentPlanRepository installmentPlanRepository,
                               InstallmentScheduleItemRepository installmentItemRepository,
                               VerificationAuthorizationService authService) {
        this(dueDateRepository, reminderRepository, debtService, installmentPlanRepository,
                installmentItemRepository, authService, null,
                "group_01", List.of("Afifa", "Mufliha", "Musarrat", "Sayma"),
                7, 3, 3, "Asia/Dhaka");
    }

    public LocalDate currentLocalDate() {
        return LocalDate.now(zoneId);
    }

    public int getPreDeadlineDays() {
        return preDeadlineDays;
    }

    public int getOverdueRepeatDays() {
        return overdueRepeatDays;
    }

    public int getDefaultDueDays() {
        return defaultDueDays;
    }

    /**
     * Assigns or updates the due date for an active debtor-creditor debt relationship.
     * Restricted strictly to the creditor or a group administrator; debtors cannot push back their own deadline.
     */
    @Transactional
    public DebtDueDate assignDueDate(String groupId,
                                     String actingUserId,
                                     String fromUserId,
                                     String toUserId,
                                     LocalDate dueDate,
                                     LocalDate today,
                                     String note) {
        String cleanGroupId = requireGroupId(groupId);
        String actor = requireGroupAccess(cleanGroupId, actingUserId);

        if (fromUserId == null || fromUserId.isBlank() || toUserId == null || toUserId.isBlank()) {
            throw new IllegalArgumentException("Debtor and creditor usernames are required.");
        }
        String cleanFrom = fromUserId.trim();
        String cleanTo = toUserId.trim();
        if (cleanFrom.equalsIgnoreCase(cleanTo)) {
            throw new IllegalArgumentException("Debtor and creditor must be two different group members.");
        }
        if (dueDate == null) {
            throw new IllegalArgumentException("Due date is required.");
        }
        LocalDate effectiveToday = today != null ? today : currentLocalDate();
        if (dueDate.isBefore(effectiveToday)) {
            throw new IllegalArgumentException("Due date cannot be in the past.");
        }
        if (note != null && note.trim().length() > 255) {
            throw new IllegalArgumentException("Note cannot exceed 255 characters.");
        }

        boolean isAdmin = isGroupAdmin(cleanGroupId, actor);
        boolean isCreditor = actor.equalsIgnoreCase(cleanTo);
        if (!isCreditor && !isAdmin) {
            throw new SecurityException("Only the creditor (" + cleanTo + ") or a group administrator can manage this due date.");
        }

        debtService.acquireGroupLock(cleanGroupId);

        DebtOverview overview = debtService.getOverview(cleanGroupId, resolveMembersForGroup(cleanGroupId));
        PairBalance pairBalance = resolvePairBalance(overview, cleanFrom, cleanTo);
        if (pairBalance.remainingAmount.signum() <= 0) {
            throw new IllegalStateException("No outstanding debt exists between "
                    + pairBalance.debtorId + " and " + pairBalance.creditorId + " in group " + cleanGroupId + ".");
        }

        String pairKey = buildCanonicalPairKey(cleanGroupId, pairBalance.debtorId, pairBalance.creditorId);
        Optional<InstallmentPlan> activePlan = findActiveInstallmentPlan(cleanGroupId, pairBalance.debtorId, pairBalance.creditorId);
        if (activePlan.isPresent()) {
            throw new IllegalStateException("This debt is governed by active installment plan #"
                    + activePlan.get().getId() + ". Manage its schedule deadlines under Installments.");
        }

        LocalDateTime now = LocalDateTime.now(zoneId);
        DebtDueDate record = dueDateRepository.findByActivePairKey(pairKey).orElse(null);
        if (record == null) {
            record = new DebtDueDate();
            record.setGroupId(cleanGroupId);
            record.setFromUserId(pairBalance.debtorId);
            record.setToUserId(pairBalance.creditorId);
            record.setOriginalDebtSnapshot(pairBalance.remainingAmount);
            record.setStatus(DueDateStatus.ACTIVE);
            record.setActivePairKey(pairKey);
            record.setCreatedAt(now);
        }
        record.setDueDate(dueDate);
        record.setAssignedByUserId(actor);
        record.setNote(note != null && !note.isBlank() ? note.trim() : null);
        record.setUpdatedAt(now);

        try {
            return dueDateRepository.saveAndFlush(record);
        } catch (DataIntegrityViolationException ex) {
            if (isConstraintViolation(ex, DebtDueDate.ACTIVE_PAIR_CONSTRAINT)) {
                throw new IllegalStateException("A due date record was concurrently created for this debt. Please retry.");
            }
            throw ex;
        }
    }

    /**
     * Synchronizes group obligations against authoritative ledger balances, detects overdue debts,
     * and generates idempotent PRE_DEADLINE, OVERDUE_INITIAL, and OVERDUE_FOLLOWUP reminders.
     * Avoids duplicate reminders for debts already governed by an ACTIVE Feature 13 installment plan.
     */
    @Transactional
    public List<DebtReminder> processReminders(String groupId, LocalDate today) {
        String cleanGroupId = requireGroupId(groupId);
        LocalDate effectiveToday = today != null ? today : currentLocalDate();

        debtService.acquireGroupLock(cleanGroupId);

        DebtOverview overview = debtService.getOverview(cleanGroupId, resolveMembersForGroup(cleanGroupId));
        List<InstallmentPlan> activePlans = installmentPlanRepository
                .findByGroupIdAndStatus(cleanGroupId, InstallmentPlanStatus.ACTIVE);
        Map<String, InstallmentPlan> activePlanByPair = new HashMap<>();
        for (InstallmentPlan plan : activePlans) {
            String key = buildCanonicalPairKey(cleanGroupId, plan.getFromUserId(), plan.getToUserId());
            if (key != null) {
                activePlanByPair.put(key, plan);
            }
        }

        List<DebtDueDate> syncedDueDates = syncDueDatesInternal(cleanGroupId, overview, activePlanByPair.keySet(), effectiveToday);

        List<DebtReminder> createdReminders = new ArrayList<>();

        // Pass A: Direct / simplified debts NOT governed by an ACTIVE Feature 13 installment plan
        for (DebtDueDate dueDate : syncedDueDates) {
            if (dueDate.getStatus() != DueDateStatus.ACTIVE || dueDate.getId() == null) {
                continue;
            }
            String pairKey = dueDate.getActivePairKey();
            if (pairKey != null && activePlanByPair.containsKey(pairKey)) {
                continue;
            }

            BigDecimal remaining = resolvePairBalance(overview, dueDate.getFromUserId(), dueDate.getToUserId()).remainingAmount;
            if (remaining.signum() <= 0) {
                continue;
            }

            List<DebtOverdueCalculator.ReminderCandidate> candidates = DebtOverdueCalculator.evaluateCandidates(
                    ReminderTargetType.DEBT_PAIR,
                    dueDate.getId(),
                    remaining,
                    dueDate.getDueDate(),
                    effectiveToday,
                    preDeadlineDays,
                    overdueRepeatDays
            );

            emitFirstUnrecordedCandidate(
                    candidates,
                    cleanGroupId,
                    ReminderTargetType.DEBT_PAIR,
                    dueDate.getId(),
                    dueDate.getFromUserId(),
                    dueDate.getToUserId(),
                    dueDate.getDueDate(),
                    dueDate.getOriginalDebtSnapshot(),
                    remaining,
                    null,
                    effectiveToday,
                    createdReminders
            );
        }

        // Pass B: Active Feature 13 installment items (per-installment schedule deadlines)
        for (InstallmentPlan plan : activePlans) {
            BigDecimal pairRemaining = resolvePairBalance(overview, plan.getFromUserId(), plan.getToUserId()).remainingAmount;
            if (pairRemaining.signum() <= 0) {
                continue;
            }

            List<InstallmentScheduleItem> items = installmentItemRepository.findByPlanIdOrderByInstallmentNumberAsc(plan.getId());
            for (InstallmentScheduleItem item : items) {
                if (item.getStatus() != InstallmentItemStatus.PENDING
                        && item.getStatus() != InstallmentItemStatus.PENDING_VERIFICATION) {
                    continue;
                }
                if (item.getId() == null || item.getDueDate() == null) {
                    continue;
                }

                BigDecimal itemRemaining = item.getScheduledAmount().min(pairRemaining).setScale(2, RoundingMode.HALF_UP);
                if (itemRemaining.signum() <= 0) {
                    continue;
                }

                List<DebtOverdueCalculator.ReminderCandidate> candidates = DebtOverdueCalculator.evaluateCandidates(
                        ReminderTargetType.INSTALLMENT_ITEM,
                        item.getId(),
                        itemRemaining,
                        item.getDueDate(),
                        effectiveToday,
                        preDeadlineDays,
                        overdueRepeatDays
                );

                emitFirstUnrecordedCandidate(
                        candidates,
                        cleanGroupId,
                        ReminderTargetType.INSTALLMENT_ITEM,
                        item.getId(),
                        plan.getFromUserId(),
                        plan.getToUserId(),
                        item.getDueDate(),
                        item.getScheduledAmount(),
                        itemRemaining,
                        "Installment #" + item.getInstallmentNumber() + " (Plan #" + plan.getId() + ")",
                        effectiveToday,
                        createdReminders
                );
            }
        }

        return createdReminders;
    }

    /**
     * Scheduled/batch entry point across the default group, all registered app groups,
     * and any groups with active due dates or active installment plans.
     * Operates dynamically with no HTTP session dependency.
     */
    @Transactional
    public List<DebtReminder> processAllTrackedGroups(LocalDate today) {
        LocalDate effectiveToday = today != null ? today : currentLocalDate();
        Set<String> groupIds = new LinkedHashSet<>();
        groupIds.add(defaultGroupId);
        if (appGroupRepository != null) {
            for (AppGroup g : appGroupRepository.findAll()) {
                if (g.getWorkspaceKey() != null && !g.getWorkspaceKey().isBlank()) {
                    groupIds.add(g.getWorkspaceKey().trim());
                }
            }
        }
        for (DebtDueDate d : dueDateRepository.findByStatus(DueDateStatus.ACTIVE)) {
            if (d.getGroupId() != null && !d.getGroupId().isBlank()) {
                groupIds.add(d.getGroupId().trim());
            }
        }
        List<InstallmentPlan> activePlans = installmentPlanRepository.findByStatus(InstallmentPlanStatus.ACTIVE);
        if (activePlans != null) {
            for (InstallmentPlan p : activePlans) {
                if (p.getGroupId() != null && !p.getGroupId().isBlank()) {
                    groupIds.add(p.getGroupId().trim());
                }
            }
        }
        List<DebtReminder> total = new ArrayList<>();
        for (String gid : groupIds) {
            try {
                total.addAll(processReminders(gid, effectiveToday));
            } catch (RuntimeException ex) {
                log.warn("Debt reminder scan skipped group [{}]: {}", gid, ex.getMessage());
            }
        }
        return total;
    }

    /**
     * Authorizes that an acting user belongs to the requested group before running write/scan actions.
     */
    @Transactional(readOnly = true)
    public String authorizeGroupMember(String groupId, String actingUserId) {
        return requireGroupAccess(requireGroupId(groupId), actingUserId);
    }

    /**
     * Builds the read-only DTO-driven Overdue Dashboard for an authorized group member without writing
     * to the database during GET requests. Unconfigured debts still show their default due-date window.
     */
    @Transactional(readOnly = true)
    public OverdueDashboardDTO getOverdueDashboard(String groupId, String actingUserId, LocalDate today) {
        String cleanGroupId = requireGroupId(groupId);
        String actor = requireGroupAccess(cleanGroupId, actingUserId);
        LocalDate effectiveToday = today != null ? today : currentLocalDate();
        boolean isAdmin = isGroupAdmin(cleanGroupId, actor);

        DebtOverview overview = debtService.getOverview(cleanGroupId, resolveMembersForGroup(cleanGroupId));
        List<InstallmentPlan> activePlans = installmentPlanRepository
                .findByGroupIdAndStatus(cleanGroupId, InstallmentPlanStatus.ACTIVE);
        Map<String, InstallmentPlan> activePlanByPair = new HashMap<>();
        for (InstallmentPlan plan : activePlans) {
            String key = buildCanonicalPairKey(cleanGroupId, plan.getFromUserId(), plan.getToUserId());
            if (key != null) {
                activePlanByPair.put(key, plan);
            }
        }

        List<DebtDueDate> syncedDueDates = readOnlyDueDateProjections(cleanGroupId, overview, activePlanByPair.keySet(), effectiveToday);

        List<OverdueDebtViewDTO> allObligations = new ArrayList<>();
        List<OverdueDebtViewDTO> overdueItems = new ArrayList<>();
        List<OverdueDebtViewDTO> upcomingItems = new ArrayList<>();
        int dueSoonCount = 0;
        int dueTodayCount = 0;
        Map<String, BigDecimal> overdueContributionByPair = new LinkedHashMap<>();
        Map<String, BigDecimal> pairRemainingCache = new LinkedHashMap<>();

        // Direct debts (excluding pairs governed by an ACTIVE installment plan)
        for (DebtDueDate dueDate : syncedDueDates) {
            if (dueDate.getStatus() != DueDateStatus.ACTIVE) {
                continue;
            }
            String pairKey = dueDate.getActivePairKey();
            if (pairKey != null && activePlanByPair.containsKey(pairKey)) {
                continue;
            }

            BigDecimal remaining = resolvePairBalance(overview, dueDate.getFromUserId(), dueDate.getToUserId()).remainingAmount;
            if (remaining.signum() <= 0) {
                continue;
            }

            OverdueStatus status = DebtOverdueCalculator.evaluateStatus(remaining, dueDate.getDueDate(), effectiveToday, preDeadlineDays);
            long daysOverdue = DebtOverdueCalculator.calculateDaysOverdue(remaining, dueDate.getDueDate(), effectiveToday);
            long daysUntil = DebtOverdueCalculator.calculateDaysUntilDue(dueDate.getDueDate(), effectiveToday);
            boolean canManage = isAdmin || actor.equalsIgnoreCase(dueDate.getToUserId());

            OverdueDebtViewDTO dto = OverdueDebtViewDTO.create(
                    ReminderTargetType.DEBT_PAIR,
                    dueDate.getId(),
                    null,
                    null,
                    cleanGroupId,
                    dueDate.getFromUserId(),
                    dueDate.getToUserId(),
                    dueDate.getOriginalDebtSnapshot(),
                    remaining,
                    dueDate.getDueDate(),
                    status,
                    daysOverdue,
                    daysUntil,
                    false,
                    canManage,
                    false,
                    dueDate.getNote()
            );

            allObligations.add(dto);
            if (status == OverdueStatus.OVERDUE) {
                overdueItems.add(dto);
                if (pairKey != null) {
                    overdueContributionByPair.merge(pairKey, remaining, BigDecimal::add);
                    pairRemainingCache.put(pairKey, remaining);
                }
            } else {
                upcomingItems.add(dto);
                if (status == OverdueStatus.DUE_SOON) {
                    dueSoonCount++;
                } else if (status == OverdueStatus.DUE_TODAY) {
                    dueTodayCount++;
                }
            }
        }

        // Installment obligations for ACTIVE Feature 13 plans
        for (InstallmentPlan plan : activePlans) {
            String pairKey = buildCanonicalPairKey(cleanGroupId, plan.getFromUserId(), plan.getToUserId());
            BigDecimal pairRemaining = resolvePairBalance(overview, plan.getFromUserId(), plan.getToUserId()).remainingAmount;
            if (pairRemaining.signum() <= 0) {
                continue;
            }
            if (pairKey != null) {
                pairRemainingCache.put(pairKey, pairRemaining);
            }

            List<InstallmentScheduleItem> items = installmentItemRepository.findByPlanIdOrderByInstallmentNumberAsc(plan.getId());
            for (InstallmentScheduleItem item : items) {
                if (item.getStatus() != InstallmentItemStatus.PENDING
                        && item.getStatus() != InstallmentItemStatus.PENDING_VERIFICATION) {
                    continue;
                }
                BigDecimal itemRemaining = item.getScheduledAmount().min(pairRemaining).setScale(2, RoundingMode.HALF_UP);
                if (itemRemaining.signum() <= 0) {
                    continue;
                }

                OverdueStatus status = DebtOverdueCalculator.evaluateStatus(itemRemaining, item.getDueDate(), effectiveToday, preDeadlineDays);
                long daysOverdue = DebtOverdueCalculator.calculateDaysOverdue(itemRemaining, item.getDueDate(), effectiveToday);
                long daysUntil = DebtOverdueCalculator.calculateDaysUntilDue(item.getDueDate(), effectiveToday);

                OverdueDebtViewDTO dto = OverdueDebtViewDTO.create(
                        ReminderTargetType.INSTALLMENT_ITEM,
                        item.getId(),
                        plan.getId(),
                        item.getInstallmentNumber(),
                        cleanGroupId,
                        plan.getFromUserId(),
                        plan.getToUserId(),
                        item.getScheduledAmount(),
                        itemRemaining,
                        item.getDueDate(),
                        status,
                        daysOverdue,
                        daysUntil,
                        true,
                        false,
                        item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION,
                        "Installment #" + item.getInstallmentNumber() + " (Plan #" + plan.getId() + ")"
                );

                allObligations.add(dto);
                if (status == OverdueStatus.OVERDUE) {
                    overdueItems.add(dto);
                    if (pairKey != null) {
                        overdueContributionByPair.merge(pairKey, itemRemaining, BigDecimal::add);
                    }
                } else {
                    upcomingItems.add(dto);
                    if (status == OverdueStatus.DUE_SOON) {
                        dueSoonCount++;
                    } else if (status == OverdueStatus.DUE_TODAY) {
                        dueTodayCount++;
                    }
                }
            }
        }

        // Cap each pair's overdue sum at its actual authoritative remaining ledger balance
        BigDecimal totalOverdue = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (Map.Entry<String, BigDecimal> entry : overdueContributionByPair.entrySet()) {
            BigDecimal cap = pairRemainingCache.getOrDefault(entry.getKey(), entry.getValue());
            totalOverdue = totalOverdue.add(entry.getValue().min(cap));
        }

        BigDecimal totalActive = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        if (overview != null && overview.getSimplifiedPayments() != null) {
            for (DebtEdge edge : overview.getSimplifiedPayments()) {
                if (edge.getAmount() != null && edge.getAmount().signum() > 0) {
                    totalActive = totalActive.add(edge.getAmount());
                }
            }
        }

        overdueItems.sort(Comparator.comparing(OverdueDebtViewDTO::getDueDate));
        upcomingItems.sort(Comparator.comparing(OverdueDebtViewDTO::getDueDate));
        allObligations.sort(Comparator.comparing(OverdueDebtViewDTO::getDueDate));

        int unreadForUser = reminderRepository
                .findByGroupIdAndDebtorUserIdAndDeliveryStatusOrderByCreatedAtDescIdDesc(
                        cleanGroupId, canonicalMemberName(cleanGroupId, actor), ReminderDeliveryStatus.SENT)
                .size();

        return new OverdueDashboardDTO(
                cleanGroupId,
                effectiveToday,
                overdueItems,
                upcomingItems,
                allObligations,
                dueSoonCount,
                dueTodayCount,
                totalOverdue,
                totalActive,
                unreadForUser,
                isAdmin
        );
    }

    /**
     * Returns persistent reminder history the acting user is authorized to view.
     * Admins see group-wide history; non-admins see only reminders where they are debtor or creditor.
     */
    @Transactional(readOnly = true)
    public List<DebtReminderDTO> getAuthorizedReminderHistory(String groupId,
                                                              String actingUserId,
                                                              String recipientFilter) {
        String cleanGroupId = requireGroupId(groupId);
        String actor = requireGroupAccess(cleanGroupId, actingUserId);
        boolean isAdmin = isGroupAdmin(cleanGroupId, actor);

        if (recipientFilter != null && !recipientFilter.isBlank()) {
            String target = recipientFilter.trim();
            if (!isAdmin && !target.equalsIgnoreCase(actor)) {
                throw new SecurityException("Access denied: you can only filter reminder history for your own account.");
            }
            return reminderRepository.findByGroupIdAndDebtorUserIdOrderByCreatedAtDescIdDesc(
                            cleanGroupId, canonicalMemberName(cleanGroupId, target))
                    .stream()
                    .map(r -> DebtReminderDTO.fromEntity(r, actor))
                    .toList();
        }

        List<DebtReminder> all = reminderRepository.findByGroupIdOrderByCreatedAtDescIdDesc(cleanGroupId);
        return all.stream()
                .filter(r -> isAdmin
                        || actor.equalsIgnoreCase(r.getDebtorUserId())
                        || actor.equalsIgnoreCase(r.getCreditorUserId()))
                .map(r -> DebtReminderDTO.fromEntity(r, actor))
                .toList();
    }

    /**
     * Marks an in-app reminder as acknowledged by its recipient debtor while keeping persistent history intact.
     */
    @Transactional
    public DebtReminder acknowledgeReminder(String groupId, Long reminderId, String actingUserId) {
        String cleanGroupId = requireGroupId(groupId);
        String actor = requireGroupAccess(cleanGroupId, actingUserId);

        DebtReminder reminder = reminderRepository.findByIdForUpdate(reminderId)
                .orElseThrow(() -> new IllegalArgumentException("Reminder not found: #" + reminderId));
        if (!reminder.getGroupId().equalsIgnoreCase(cleanGroupId)) {
            throw new SecurityException("Access denied: reminder #" + reminderId + " belongs to another group.");
        }
        if (!actor.equalsIgnoreCase(reminder.getDebtorUserId())) {
            throw new SecurityException("Only the recipient (" + reminder.getDebtorUserId() + ") can acknowledge this reminder.");
        }
        if (reminder.getDeliveryStatus() != ReminderDeliveryStatus.ACKNOWLEDGED) {
            reminder.setDeliveryStatus(ReminderDeliveryStatus.ACKNOWLEDGED);
            reminder.setAcknowledgedAt(LocalDateTime.now(zoneId));
            return reminderRepository.save(reminder);
        }
        return reminder;
    }

    /**
     * Feature 12 Lifecycle Hook: runs synchronously inside PaymentVerificationService's transaction.
     * Closes active due dates cleanly when confirmed payments settle a debt to zero; leaves rejected
     * or disputed claims untouched so unpaid obligations remain accurately tracked.
     */
    @Override
    @Transactional
    public void onVerificationConfirmed(PaymentVerification verification) {
        if (verification == null) {
            return;
        }
        if (verification.getStatus() != VerificationStatus.CONFIRMED
                && verification.getStatus() != VerificationStatus.RESOLVED_CONFIRMED) {
            return;
        }
        if (verification.getGroupId() == null || verification.getFromUserId() == null || verification.getToUserId() == null) {
            return;
        }
        String cleanGroupId = verification.getGroupId().trim();
        String pairKey = buildCanonicalPairKey(cleanGroupId, verification.getFromUserId(), verification.getToUserId());
        if (pairKey == null) {
            return;
        }

        DebtOverview overview = debtService.getOverview(cleanGroupId, resolveMembersForGroup(cleanGroupId));
        BigDecimal remaining = resolvePairBalance(overview, verification.getFromUserId(), verification.getToUserId()).remainingAmount;
        if (remaining.signum() <= 0) {
            dueDateRepository.findByActivePairKey(pairKey).ifPresent(dueDate -> {
                dueDate.setStatus(DueDateStatus.SETTLED);
                dueDate.setActivePairKey(null);
                LocalDateTime now = LocalDateTime.now(zoneId);
                dueDate.setSettledAt(now);
                dueDate.setUpdatedAt(now);
                dueDateRepository.save(dueDate);
            });
        }
    }

    public static String buildCanonicalPairKey(String groupId, String fromUserId, String toUserId) {
        if (groupId == null || fromUserId == null || toUserId == null) {
            return null;
        }
        return groupId.trim().toLowerCase(Locale.ROOT)
                + ":" + fromUserId.trim().toLowerCase(Locale.ROOT)
                + ":" + toUserId.trim().toLowerCase(Locale.ROOT);
    }

    // --- Internal Synchronization & Persistence Helpers ---

    /**
     * Read-only projection for GET dashboard views: filters out settled records and attaches unsaved
     * default due-date views for newly created or legacy simplified debts without mutating the database.
     */
    private List<DebtDueDate> readOnlyDueDateProjections(String cleanGroupId,
                                                         DebtOverview overview,
                                                         Set<String> activePlanPairs,
                                                         LocalDate today) {
        List<DebtDueDate> activeRecords = dueDateRepository.findByGroupIdAndStatusOrderByDueDateAsc(
                cleanGroupId, DueDateStatus.ACTIVE);
        Map<String, DebtDueDate> activeByKey = new LinkedHashMap<>();

        for (DebtDueDate record : activeRecords) {
            BigDecimal currentRemaining = resolvePairBalance(
                    overview, record.getFromUserId(), record.getToUserId()).remainingAmount;
            if (currentRemaining.signum() > 0 && record.getActivePairKey() != null) {
                activeByKey.put(record.getActivePairKey(), record);
            }
        }

        if (overview != null && overview.getSimplifiedPayments() != null) {
            for (DebtEdge edge : overview.getSimplifiedPayments()) {
                if (edge.getAmount() == null || edge.getAmount().signum() <= 0) {
                    continue;
                }
                String key = buildCanonicalPairKey(cleanGroupId, edge.getFromUserId(), edge.getToUserId());
                if (key == null || activePlanPairs.contains(key) || activeByKey.containsKey(key)) {
                    continue;
                }
                DebtDueDate virtual = new DebtDueDate();
                virtual.setGroupId(cleanGroupId);
                virtual.setFromUserId(edge.getFromUserId());
                virtual.setToUserId(edge.getToUserId());
                virtual.setDueDate(today.plusDays(defaultDueDays));
                virtual.setOriginalDebtSnapshot(edge.getAmount().setScale(2, RoundingMode.HALF_UP));
                virtual.setAssignedByUserId("SYSTEM_DEFAULT");
                virtual.setNote("Default due date (" + defaultDueDays + " days)");
                virtual.setStatus(DueDateStatus.ACTIVE);
                virtual.setActivePairKey(key);
                activeByKey.put(key, virtual);
            }
        }

        return new ArrayList<>(activeByKey.values());
    }

    private List<DebtDueDate> syncDueDatesInternal(String cleanGroupId,
                                                   DebtOverview overview,
                                                   Set<String> activePlanPairs,
                                                   LocalDate today) {
        List<DebtDueDate> activeRecords = dueDateRepository.findByGroupIdAndStatusOrderByDueDateAsc(
                cleanGroupId, DueDateStatus.ACTIVE);
        Map<String, DebtDueDate> activeByKey = new LinkedHashMap<>();
        LocalDateTime now = LocalDateTime.now(zoneId);

        for (DebtDueDate record : activeRecords) {
            BigDecimal currentRemaining = resolvePairBalance(
                    overview, record.getFromUserId(), record.getToUserId()).remainingAmount;
            if (currentRemaining.signum() <= 0) {
                record.setStatus(DueDateStatus.SETTLED);
                record.setActivePairKey(null);
                record.setSettledAt(now);
                record.setUpdatedAt(now);
                dueDateRepository.save(record);
            } else if (record.getActivePairKey() != null) {
                activeByKey.put(record.getActivePairKey(), record);
            }
        }

        // Safely assign default due dates to any unconfigured simplified debts (pre-Feature-14 or newly added)
        if (overview != null && overview.getSimplifiedPayments() != null) {
            for (DebtEdge edge : overview.getSimplifiedPayments()) {
                if (edge.getAmount() == null || edge.getAmount().signum() <= 0) {
                    continue;
                }
                String key = buildCanonicalPairKey(cleanGroupId, edge.getFromUserId(), edge.getToUserId());
                if (key == null || activePlanPairs.contains(key) || activeByKey.containsKey(key)) {
                    continue;
                }
                DebtDueDate created = createDefaultDueDateIdempotently(cleanGroupId, edge, key, today, now);
                if (created != null) {
                    activeByKey.put(key, created);
                } else {
                    dueDateRepository.findByActivePairKey(key).ifPresent(existing -> activeByKey.put(key, existing));
                }
            }
        }

        return new ArrayList<>(activeByKey.values());
    }

    private DebtDueDate createDefaultDueDateIdempotently(String groupId,
                                                         DebtEdge edge,
                                                         String pairKey,
                                                         LocalDate today,
                                                         LocalDateTime now) {
        DebtDueDate record = new DebtDueDate();
        record.setGroupId(groupId);
        record.setFromUserId(edge.getFromUserId());
        record.setToUserId(edge.getToUserId());
        record.setDueDate(today.plusDays(defaultDueDays));
        record.setOriginalDebtSnapshot(edge.getAmount().setScale(2, RoundingMode.HALF_UP));
        record.setAssignedByUserId("SYSTEM_DEFAULT");
        record.setNote("Default due date (" + defaultDueDays + " days)");
        record.setStatus(DueDateStatus.ACTIVE);
        record.setActivePairKey(pairKey);
        record.setCreatedAt(now);
        record.setUpdatedAt(now);

        return executeIsolatedSave(
                () -> dueDateRepository.saveAndFlush(record),
                DebtDueDate.ACTIVE_PAIR_CONSTRAINT
        );
    }

    private void emitFirstUnrecordedCandidate(List<DebtOverdueCalculator.ReminderCandidate> candidates,
                                              String groupId,
                                              ReminderTargetType targetType,
                                              Long targetId,
                                              String debtorUserId,
                                              String creditorUserId,
                                              LocalDate dueDate,
                                              BigDecimal originalAmount,
                                              BigDecimal remainingAmount,
                                              String contextPrefix,
                                              LocalDate effectiveToday,
                                              List<DebtReminder> createdReminders) {
        LocalDate lastOverdueSentDate = findLatestOverdueSentDate(targetType, targetId, dueDate);
        List<DebtOverdueCalculator.ReminderCandidate> eligible = DebtOverdueCalculator.filterEligibleForDate(
                candidates, lastOverdueSentDate, effectiveToday, overdueRepeatDays);

        for (DebtOverdueCalculator.ReminderCandidate candidate : eligible) {
            if (reminderRepository.existsByIdempotencyKey(candidate.idempotencyKey())) {
                // Re-check latest persisted overdue date in case another concurrent worker just inserted
                // OVERDUE_INITIAL after our initial read; do not cascade into same-day OVERDUE_FOLLOWUP.
                if (candidate.type() != DebtReminderType.PRE_DEADLINE) {
                    LocalDate refreshedLastOverdue = findLatestOverdueSentDate(targetType, targetId, dueDate);
                    boolean followUpSuppressed = DebtOverdueCalculator.filterEligibleForDate(
                            candidates, refreshedLastOverdue, effectiveToday, overdueRepeatDays)
                            .stream()
                            .noneMatch(c -> c.type() == DebtReminderType.OVERDUE_FOLLOWUP);
                    if (followUpSuppressed) {
                        break;
                    }
                }
                continue;
            }
            DebtReminder reminder = new DebtReminder();
            reminder.setGroupId(groupId);
            reminder.setTargetType(targetType);
            reminder.setTargetId(targetId);
            reminder.setDebtorUserId(debtorUserId);
            reminder.setCreditorUserId(creditorUserId);
            reminder.setReminderType(candidate.type());
            reminder.setDeliveryStatus(ReminderDeliveryStatus.SENT);
            reminder.setIdempotencyKey(candidate.idempotencyKey());
            reminder.setDueDateSnapshot(dueDate);
            reminder.setDaysOverdueAtSend(candidate.daysOverdue());
            reminder.setOriginalAmountSnapshot(originalAmount.setScale(2, RoundingMode.HALF_UP));
            reminder.setRemainingAmountSnapshot(remainingAmount.setScale(2, RoundingMode.HALF_UP));
            reminder.setMessage(buildReminderMessage(
                    candidate.type(), debtorUserId, creditorUserId, remainingAmount, dueDate, candidate.daysOverdue(), contextPrefix));
            reminder.setCreatedAt(LocalDateTime.now(zoneId));
            reminder.setReminderDate(effectiveToday);

            DebtReminder saved = executeIsolatedSave(
                    () -> reminderRepository.saveAndFlush(reminder),
                    DebtReminder.IDEMPOTENCY_CONSTRAINT
            );
            if (saved != null) {
                createdReminders.add(saved);
            }
            // Stop either way: if saved, emit at most one per run; if null (concurrent 23505), prevent cascading.
            break;
        }
    }

    private LocalDate findLatestOverdueSentDate(ReminderTargetType targetType, Long targetId, LocalDate dueDate) {
        List<DebtReminder> existing = reminderRepository
                .findByTargetTypeAndTargetIdAndDueDateSnapshotOrderByCreatedAtDescIdDesc(targetType, targetId, dueDate);
        if (existing == null || existing.isEmpty()) {
            return null;
        }
        LocalDate latest = null;
        for (DebtReminder r : existing) {
            if (r.getReminderType() == DebtReminderType.OVERDUE_INITIAL
                    || r.getReminderType() == DebtReminderType.OVERDUE_FOLLOWUP) {
                LocalDate date = r.getReminderDate() != null
                        ? r.getReminderDate()
                        : (r.getCreatedAt() != null ? r.getCreatedAt().toLocalDate() : null);
                if (date != null && (latest == null || date.isAfter(latest))) {
                    latest = date;
                }
            }
        }
        return latest;
    }

    private <T> T executeIsolatedSave(java.util.function.Supplier<T> action, String constraintName) {
        try {
            if (requiresNewTx != null) {
                return requiresNewTx.execute(status -> action.get());
            }
            return action.get();
        } catch (DataIntegrityViolationException ex) {
            if (isConstraintViolation(ex, constraintName)) {
                log.debug("Skipped duplicate concurrent insert blocked by constraint [{}].", constraintName);
                return null;
            }
            throw ex;
        }
    }

    private String buildReminderMessage(DebtReminderType type,
                                        String debtor,
                                        String creditor,
                                        BigDecimal remaining,
                                        LocalDate dueDate,
                                        long daysOverdue,
                                        String contextPrefix) {
        String prefix = (contextPrefix != null && !contextPrefix.isBlank()) ? contextPrefix + ": " : "";
        String amountStr = "৳" + remaining.setScale(2, RoundingMode.HALF_UP).toPlainString();
        String msg = switch (type) {
            case PRE_DEADLINE -> prefix + "Reminder for " + debtor + ": " + amountStr + " owed to "
                    + creditor + " is due on " + dueDate + ".";
            case OVERDUE_INITIAL -> prefix + "Overdue alert for " + debtor + ": " + amountStr + " owed to "
                    + creditor + " was due on " + dueDate + " (" + daysOverdue + " day(s) overdue).";
            case OVERDUE_FOLLOWUP -> prefix + "Follow-up overdue notice for " + debtor + ": " + amountStr + " owed to "
                    + creditor + " remains unpaid (" + daysOverdue + " day(s) past " + dueDate + ").";
        };
        return msg.length() > 500 ? msg.substring(0, 500) : msg;
    }

    private Optional<InstallmentPlan> findActiveInstallmentPlan(String groupId, String fromUserId, String toUserId) {
        String key = InstallmentPlanService.buildCanonicalActivePlanKey(groupId, fromUserId, toUserId);
        if (key == null) {
            return Optional.empty();
        }
        return installmentPlanRepository.findByActivePlanKey(key)
                .filter(p -> p.getStatus() == InstallmentPlanStatus.ACTIVE);
    }

    private PairBalance resolvePairBalance(DebtOverview overview, String fromUserId, String toUserId) {
        String canonicalFrom = fromUserId.trim();
        String canonicalTo = toUserId.trim();
        BigDecimal owes = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal isOwed = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        if (overview != null && overview.getBalances() != null) {
            for (MemberBalance b : overview.getBalances()) {
                if (b.getUserId().equalsIgnoreCase(canonicalFrom)) {
                    canonicalFrom = b.getUserId();
                    owes = b.isOwing() ? b.getAbsoluteBalance().setScale(2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                }
                if (b.getUserId().equalsIgnoreCase(canonicalTo)) {
                    canonicalTo = b.getUserId();
                    isOwed = b.isOwed() ? b.getAbsoluteBalance().setScale(2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                }
            }
        }
        BigDecimal remaining = owes.min(isOwed).max(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        return new PairBalance(canonicalFrom, canonicalTo, remaining);
    }

    private List<String> resolveMembersForGroup(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return List.of();
        }
        String clean = groupId.trim();
        if (clean.equalsIgnoreCase(defaultGroupId)) {
            return groupMembers;
        }
        if (clean.startsWith("grp_") && groupService != null) {
            return groupService.findByWorkspaceKey(clean)
                    .map(group -> groupService.getMembers(group.getId()).stream()
                            .map(AppGroupMember::getMemberDisplayName)
                            .toList())
                    .orElse(List.of());
        }
        return List.of();
    }

    private boolean isGroupAdmin(String groupId, String actor) {
        if (actor == null || actor.isBlank()) {
            return false;
        }
        if (groupId.equalsIgnoreCase(defaultGroupId)) {
            return authService != null && authService.isAdmin(actor);
        }
        if (groupId.startsWith("grp_") && groupService != null) {
            return groupService.findByWorkspaceKey(groupId)
                    .map(group -> {
                        String ownerUsername = group.getOwnerUsername();
                        if (ownerUsername == null) {
                            return false;
                        }
                        if (actor.equalsIgnoreCase(ownerUsername)) {
                            return true;
                        }
                        return groupService.getMembers(group.getId()).stream()
                                .anyMatch(m -> ownerUsername.equalsIgnoreCase(m.getMemberUsername())
                                        && actor.equalsIgnoreCase(m.getMemberDisplayName()));
                    })
                    .orElse(false);
        }
        return false;
    }

    private String canonicalMemberName(String groupId, String user) {
        String trimmed = user.trim();
        for (String member : resolveMembersForGroup(groupId)) {
            if (member.equalsIgnoreCase(trimmed)) {
                return member;
            }
        }
        return trimmed;
    }

    private String requireGroupAccess(String groupId, String actingUserId) {
        if (actingUserId == null || actingUserId.isBlank()) {
            throw new SecurityException("Access denied: authenticated user is required.");
        }
        String user = actingUserId.trim();
        if (groupId.equalsIgnoreCase(defaultGroupId)) {
            if (authService != null && authService.isAdmin(user)) {
                return canonicalMemberName(groupId, user);
            }
            boolean inGroup = groupMembers.stream().anyMatch(m -> m.equalsIgnoreCase(user));
            if (inGroup) {
                return canonicalMemberName(groupId, user);
            }
            DebtOverview overview = debtService.getOverview(groupId, groupMembers);
            if (overview != null && overview.getBalances() != null) {
                for (MemberBalance b : overview.getBalances()) {
                    if (b.getUserId().equalsIgnoreCase(user)) {
                        return b.getUserId();
                    }
                }
            }
            throw new SecurityException("Access denied: user '" + user + "' is not a member of group " + groupId + ".");
        }
        if (groupId.startsWith("grp_")) {
            if (groupService == null) {
                throw new SecurityException("Access denied: group membership service unavailable for group " + groupId + ".");
            }
            AppGroup group = groupService.findByWorkspaceKey(groupId)
                    .orElseThrow(() -> new SecurityException("Access denied: group " + groupId + " does not exist."));
            List<AppGroupMember> members = groupService.getMembers(group.getId());
            for (AppGroupMember m : members) {
                if (user.equalsIgnoreCase(m.getMemberDisplayName()) || user.equalsIgnoreCase(m.getMemberUsername())) {
                    return m.getMemberDisplayName();
                }
            }
            throw new SecurityException("Access denied: user '" + user + "' is not a member of group " + groupId + ".");
        }
        if (groupId.startsWith("personal_")) {
            if (groupId.equalsIgnoreCase("personal_" + user.toLowerCase(Locale.ROOT))) {
                return user;
            }
            if (userRepository != null) {
                Optional<AppUser> appUser = userRepository.findByDisplayNameIgnoreCase(user);
                if (appUser.isPresent() && groupId.equalsIgnoreCase("personal_" + appUser.get().getUsername())) {
                    return user;
                }
            }
            throw new SecurityException("Access denied: user '" + user + "' is not authorized for personal workspace " + groupId + ".");
        }
        throw new SecurityException("Access denied: user '" + user + "' is not authorized for group " + groupId + ".");
    }

    private String requireGroupId(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            throw new IllegalArgumentException("Group ID is required.");
        }
        return groupId.trim();
    }

    private boolean isConstraintViolation(DataIntegrityViolationException ex, String constraintName) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException cve) {
                if ("23505".equals(cve.getSQLState()) && cve.getConstraintName() != null
                        && cve.getConstraintName().equalsIgnoreCase(constraintName)) {
                    return true;
                }
            }
            if (current instanceof java.sql.SQLException sqlEx) {
                if ("23505".equals(sqlEx.getSQLState()) && sqlEx.getMessage() != null
                        && sqlEx.getMessage().toLowerCase(Locale.ROOT).contains(constraintName.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private record PairBalance(String debtorId, String creditorId, BigDecimal remainingAmount) {}
}
