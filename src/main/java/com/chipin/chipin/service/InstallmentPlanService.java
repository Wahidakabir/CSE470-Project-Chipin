package com.chipin.chipin.service;

import com.chipin.chipin.dto.DebtOverview;
import com.chipin.chipin.dto.InstallmentPlanResponseDTO;
import com.chipin.chipin.dto.InstallmentScheduleItemDTO;
import com.chipin.chipin.dto.MemberBalance;
import com.chipin.chipin.model.*;
import com.chipin.chipin.repository.InstallmentPlanRepository;
import com.chipin.chipin.repository.InstallmentScheduleItemRepository;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Service implementing Feature 13: Installment-Based Debt Repayment System.
 * Reuses Feature 1 (DebtSimplificationService) as the single authoritative source of
 * truth for balances and settlements, and integrates with Feature 12
 * (PaymentVerificationService) for payment proof submission and confirmation.
 */
@Service
public class InstallmentPlanService implements PaymentVerificationLifecycleListener {

    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final InstallmentPlanRepository planRepository;
    private final InstallmentScheduleItemRepository scheduleItemRepository;
    private final PaymentVerificationRepository verificationRepository;
    private final DebtSimplificationService debtService;
    private final PaymentVerificationService paymentVerificationService;
    private final VerificationAuthorizationService authService;
    private final TrustService trustService;
    private final AccountStatusService accountStatus;

    @Autowired(required = false)
    private GroupService groupService;

    @Autowired(required = false)
    private com.chipin.chipin.repository.AppUserRepository userRepository;

    public void setGroupSupport(GroupService groupService, com.chipin.chipin.repository.AppUserRepository userRepository) {
        this.groupService = groupService;
        this.userRepository = userRepository;
    }

    
    public InstallmentPlanService(InstallmentPlanRepository planRepository,
                                  InstallmentScheduleItemRepository scheduleItemRepository,
                                  PaymentVerificationRepository verificationRepository,
                                  DebtSimplificationService debtService,
                                  PaymentVerificationService paymentVerificationService,
                                  VerificationAuthorizationService authService,
                                  TrustService trustService,
                                  AccountStatusService accountStatus) {
        this.planRepository = planRepository;
        this.scheduleItemRepository = scheduleItemRepository;
        this.verificationRepository = verificationRepository;
        this.debtService = debtService;
        this.paymentVerificationService = paymentVerificationService;
        this.authService = authService;
        this.trustService = trustService;
        this.accountStatus = accountStatus;
    }

    /**
     * Step 1 & 2: Debtor requests an installment repayment plan for an existing debt.
     * Server independently retrieves authoritative debt balance from DebtSimplificationService
     * and never trusts client-submitted total debt as authoritative.
     */
    @Transactional
    public InstallmentPlan requestPlan(String groupId,
                                       String actingUserId,
                                       String fromUserId,
                                       String toUserId,
                                       BigDecimal proposedInstallmentAmount,
                                       InstallmentFrequency frequency,
                                       LocalDate firstDueDate,
                                       String note) {
        String cleanGroupId = requireGroupId(groupId);
        if (fromUserId == null || fromUserId.isBlank() || toUserId == null || toUserId.isBlank()) {
            throw new IllegalArgumentException("Debtor and creditor usernames are required.");
        }
        String cleanFrom = fromUserId.trim();
        String cleanTo = toUserId.trim();
                accountStatus.requireCanUseFeatures(fromUserId.trim());
        if (cleanFrom.equalsIgnoreCase(cleanTo)) {
            throw new IllegalArgumentException("Debtor and creditor must be two different group members.");
        }
        if (actingUserId == null || actingUserId.isBlank() || !actingUserId.trim().equalsIgnoreCase(cleanFrom)) {
            throw new SecurityException("Only the debtor (" + cleanFrom + ") can request an installment plan for this debt.");
        }
        if (proposedInstallmentAmount == null || proposedInstallmentAmount.signum() <= 0) {
            throw new IllegalArgumentException("Proposed installment amount must be greater than zero.");
        }
        if (note != null && note.trim().length() > 255) {
            throw new IllegalArgumentException("Plan note cannot exceed 255 characters.");
        }

        BigDecimal installment = proposedInstallmentAmount.setScale(2, RoundingMode.HALF_UP);
        if (installment.signum() <= 0) {
            throw new IllegalArgumentException("Proposed installment amount must be at least ৳0.01.");
        }

        InstallmentFrequency effectiveFrequency = (frequency != null) ? frequency : InstallmentFrequency.MONTHLY;
        LocalDate effectiveFirstDueDate = (firstDueDate != null)
                ? firstDueDate
                : InstallmentScheduleCalculator.defaultFirstDueDate(effectiveFrequency, LocalDate.now());
        if (effectiveFirstDueDate.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("First due date cannot be in the past.");
        }

        DebtRelationship relationship = resolveDebtRelationship(cleanGroupId, cleanFrom, cleanTo);
        if (relationship.outstandingDebt.signum() <= 0) {
            throw new IllegalStateException("No outstanding debt exists between "
                    + relationship.debtorId + " and " + relationship.creditorId + " in group " + cleanGroupId + ".");
        }
        if (installment.compareTo(relationship.outstandingDebt) > 0) {
            throw new IllegalArgumentException("Proposed installment amount (৳" + installment
                    + ") cannot exceed the current outstanding debt (৳" + relationship.outstandingDebt + ").");
        }

        String canonicalKey = buildCanonicalActivePlanKey(cleanGroupId, relationship.debtorId, relationship.creditorId);
        boolean activeExists = planRepository.existsByActivePlanKey(canonicalKey)
                || planRepository.existsActivePlanNormalized(
                        cleanGroupId,
                        relationship.debtorId,
                        relationship.creditorId,
                        List.of(InstallmentPlanStatus.PENDING_APPROVAL, InstallmentPlanStatus.ACTIVE));
        if (activeExists) {
            throw new IllegalStateException("An active or pending installment plan already exists between "
                    + relationship.debtorId + " and " + relationship.creditorId + ".");
        }

        InstallmentPlan plan = new InstallmentPlan();
        plan.setGroupId(cleanGroupId);
        plan.setFromUserId(relationship.debtorId);
        plan.setToUserId(relationship.creditorId);
        plan.setRequestedByUserId(actingUserId.trim());
        plan.setTotalDebtSnapshot(relationship.outstandingDebt);
        plan.setProposedInstallmentAmount(installment);
        plan.setFrequency(effectiveFrequency);
        plan.setFirstDueDate(effectiveFirstDueDate);
        plan.setStatus(InstallmentPlanStatus.PENDING_APPROVAL);
        plan.setNote(note != null && !note.isBlank() ? note.trim() : null);
        plan.setActivePlanKey(canonicalKey);
        plan.setCreatedAt(LocalDateTime.now());

        try {
            return planRepository.saveAndFlush(plan);
        } catch (DataIntegrityViolationException ex) {
            if (isActivePlanConstraintViolation(ex)) {
                throw new IllegalStateException("An active or pending installment plan already exists between "
                        + relationship.debtorId + " and " + relationship.creditorId + ".");
            }
            throw ex;
        }
    }

    /**
     * Step 3 & 4: Creditor approves the plan and Chipin generates the repayment schedule.
     */
    @Transactional
    public InstallmentPlan approvePlan(String groupId, Long planId, String actingUserId, String decisionNote) {
        if (decisionNote != null && decisionNote.trim().length() > 255) {
            throw new IllegalArgumentException("Decision note cannot exceed 255 characters.");
        }

        InstallmentPlan plan = lockPlanAndVerifyGroup(groupId, planId);
        requireCreditorDecisionAuth(plan, actingUserId, "approve");

        if (plan.getStatus() != InstallmentPlanStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Installment plan cannot be approved in state: " + plan.getStatus() + ".");
        }

        BigDecimal authoritativeDebt = resolveOutstandingDebt(plan.getGroupId(), plan.getFromUserId(), plan.getToUserId());
        if (authoritativeDebt.signum() <= 0) {
            throw new IllegalStateException("Cannot approve plan: the debt between "
                    + plan.getFromUserId() + " and " + plan.getToUserId() + " is already settled.");
        }

        BigDecimal effectiveInstallment = plan.getProposedInstallmentAmount().min(authoritativeDebt);
        plan.setTotalDebtSnapshot(authoritativeDebt);
        plan.setStatus(InstallmentPlanStatus.ACTIVE);
        plan.setDecisionByUserId(actingUserId.trim());
        plan.setDecisionNote(decisionNote != null && !decisionNote.isBlank() ? decisionNote.trim() : null);
        plan.setDecidedAt(LocalDateTime.now());

        InstallmentPlan savedPlan = planRepository.save(plan);
        List<InstallmentScheduleItem> schedule = InstallmentScheduleCalculator.generateSchedule(
                savedPlan,
                authoritativeDebt,
                effectiveInstallment,
                savedPlan.getFrequency(),
                savedPlan.getFirstDueDate()
        );
        scheduleItemRepository.saveAll(schedule);
        return savedPlan;
    }

    /**
     * Step 3 (Reject): Creditor rejects the plan request. No schedule is generated and activePlanKey is released.
     */
    @Transactional
    public InstallmentPlan rejectPlan(String groupId, Long planId, String actingUserId, String decisionNote) {
        if (decisionNote != null && decisionNote.trim().length() > 255) {
            throw new IllegalArgumentException("Decision note cannot exceed 255 characters.");
        }

        InstallmentPlan plan = lockPlanAndVerifyGroup(groupId, planId);
        requireCreditorDecisionAuth(plan, actingUserId, "reject");

        if (plan.getStatus() != InstallmentPlanStatus.PENDING_APPROVAL) {
            throw new IllegalStateException("Installment plan cannot be rejected in state: " + plan.getStatus() + ".");
        }

        plan.setStatus(InstallmentPlanStatus.REJECTED);
        plan.setActivePlanKey(null);
        plan.setDecisionByUserId(actingUserId.trim());
        plan.setDecisionNote(decisionNote != null && !decisionNote.isBlank() ? decisionNote.trim() : "Rejected by creditor.");
        plan.setDecidedAt(LocalDateTime.now());

        return planRepository.save(plan);
    }

    /**
     * Cancels a PENDING_APPROVAL or ACTIVE plan (blocked if a verification claim is currently pending/disputed).
     */
    @Transactional
    public InstallmentPlan cancelPlan(String groupId, Long planId, String actingUserId, String reason) {
        if (reason != null && reason.trim().length() > 255) {
            throw new IllegalArgumentException("Cancellation note cannot exceed 255 characters.");
        }

        InstallmentPlan plan = lockPlanAndVerifyGroup(groupId, planId);
        String user = requireNonBlankUser(actingUserId);
        if (!user.equalsIgnoreCase(plan.getFromUserId()) && !user.equalsIgnoreCase(plan.getToUserId())) {
            throw new SecurityException("Only the debtor or creditor can cancel this installment plan.");
        }
        if (plan.getStatus() != InstallmentPlanStatus.PENDING_APPROVAL
                && plan.getStatus() != InstallmentPlanStatus.ACTIVE) {
            throw new IllegalStateException("Installment plan cannot be cancelled in state: " + plan.getStatus() + ".");
        }

        List<InstallmentScheduleItem> items = scheduleItemRepository.findByPlanIdOrderByInstallmentNumberAsc(plan.getId());
        boolean hasInFlightVerification = items.stream()
                .anyMatch(i -> i.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION);
        if (hasInFlightVerification) {
            throw new IllegalStateException("Cannot cancel installment plan while a payment verification is pending or disputed.");
        }

        for (InstallmentScheduleItem item : items) {
            if (item.getStatus() == InstallmentItemStatus.PENDING) {
                item.setStatus(InstallmentItemStatus.CANCELLED);
            }
        }
        if (!items.isEmpty()) {
            scheduleItemRepository.saveAll(items);
        }

        plan.setStatus(InstallmentPlanStatus.CANCELLED);
        plan.setActivePlanKey(null);
        if (plan.getDecidedAt() == null) {
            plan.setDecidedAt(LocalDateTime.now());
            plan.setDecisionByUserId(user);
        }
        if (reason != null && !reason.isBlank()) {
            plan.setDecisionNote(reason.trim());
        }
        return planRepository.save(plan);
    }

    /**
     * Step 5: Debtor submits payment proof for a scheduled installment via Feature 12 (PaymentVerificationService).
     * Supports standard scheduled payment (amount == null) or custom/early full repayment up to current debt.
     * Pending claims NEVER decrease the plan balance until confirmed.
     */
    @Transactional
    public PaymentVerification submitInstallmentPayment(String groupId,
                                                        Long planId,
                                                        Long itemId,
                                                        String actingUserId,
                                                        BigDecimal requestedAmount,
                                                        LocalDate paymentDate,
                                                        String paymentMethod,
                                                        String transactionReference,
                                                        String notes,
                                                        MultipartFile file) throws IOException {
        InstallmentPlan plan = lockPlanAndVerifyGroup(groupId, planId);
        String user = requireNonBlankUser(actingUserId);
        accountStatus.requireCanUseFeatures(user);
        if (!user.equalsIgnoreCase(plan.getFromUserId())) {
            throw new SecurityException("Only the debtor (" + plan.getFromUserId() + ") can submit payment for this installment.");
        }
        if (plan.getStatus() != InstallmentPlanStatus.ACTIVE) {
            throw new IllegalStateException("Payments can only be submitted for ACTIVE installment plans (Current status: " + plan.getStatus() + ").");
        }

        InstallmentScheduleItem item = scheduleItemRepository.findByIdForUpdate(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Installment item not found: #" + itemId));
        if (!item.getPlan().getId().equals(plan.getId())) {
            throw new IllegalArgumentException("Installment item #" + itemId + " does not belong to plan #" + planId + ".");
        }

        if (item.getStatus() == InstallmentItemStatus.PAID || item.getLinkedSettlementId() != null) {
            throw new IllegalStateException("Installment #" + item.getInstallmentNumber() + " is already paid and verified.");
        }
        if (item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION) {
            throw new IllegalStateException("Installment #" + item.getInstallmentNumber()
                    + " already has a payment verification claim awaiting confirmation.");
        }
        if (item.getStatus() != InstallmentItemStatus.PENDING) {
            throw new IllegalStateException("Installment #" + item.getInstallmentNumber()
                    + " cannot accept payment in state: " + item.getStatus() + ".");
        }

        BigDecimal authoritativeDebt = resolveOutstandingDebt(plan.getGroupId(), plan.getFromUserId(), plan.getToUserId());
        if (authoritativeDebt.signum() <= 0) {
            throw new IllegalStateException("This debt is already fully settled in the ledger.");
        }

        BigDecimal expectedScheduled = item.getScheduledAmount().min(authoritativeDebt).setScale(2, RoundingMode.HALF_UP);
        BigDecimal payAmount;
        if (requestedAmount != null) {
            if (requestedAmount.signum() <= 0) {
                throw new IllegalArgumentException("Payment amount must be greater than zero.");
            }
            payAmount = requestedAmount.setScale(2, RoundingMode.HALF_UP);
            if (payAmount.compareTo(authoritativeDebt) > 0) {
                throw new IllegalArgumentException("Payment amount (৳" + payAmount
                        + ") exceeds current outstanding debt (৳" + authoritativeDebt + ").");
            }
            boolean isScheduledPayment = payAmount.compareTo(expectedScheduled) == 0;
            boolean isFullEarlyRepayment = payAmount.compareTo(authoritativeDebt) == 0;
            if (!isScheduledPayment && !isFullEarlyRepayment) {
                if (payAmount.compareTo(expectedScheduled) < 0) {
                    throw new IllegalArgumentException("Unsupported partial payment (৳" + payAmount
                            + ") for installment #" + item.getInstallmentNumber()
                            + ". Pay the scheduled installment amount (৳" + expectedScheduled
                            + ") or the full remaining balance (৳" + authoritativeDebt + ") for early repayment.");
                }
                throw new IllegalArgumentException("Unsupported payment amount (৳" + payAmount
                        + ") for installment #" + item.getInstallmentNumber()
                        + ". Pay either the scheduled installment amount (৳" + expectedScheduled
                        + ") or the full remaining balance (৳" + authoritativeDebt + ") for early repayment.");
            }
        } else {
            payAmount = expectedScheduled;
        }

        String effectiveNotes = (notes != null && !notes.isBlank())
                ? notes.trim()
                : "Installment #" + item.getInstallmentNumber() + " (Plan #" + plan.getId() + ")";
        if (effectiveNotes.length() > 255) {
            effectiveNotes = effectiveNotes.substring(0, 255);
        }

        PaymentVerification verification = paymentVerificationService.createVerificationRequest(
                plan.getGroupId(),
                plan.getFromUserId(),
                plan.getToUserId(),
                payAmount,
                paymentDate,
                paymentMethod,
                transactionReference,
                effectiveNotes,
                file,
                item.getId()
        );

        item.setLinkedVerificationId(verification.getId());
        item.setStatus(InstallmentItemStatus.PENDING_VERIFICATION);
        scheduleItemRepository.save(item);
        return verification;
    }

    /**
     * Allows debtor to submit a payment verification for leftover debt when all original scheduled items are PAID
     * (for example if additional group expenses occurred before completion) or early payoff.
     */
    @Transactional
    public PaymentVerification submitRemainingBalancePayment(String groupId,
                                                               Long planId,
                                                               String actingUserId,
                                                               BigDecimal requestedAmount,
                                                               LocalDate paymentDate,
                                                               String paymentMethod,
                                                               String transactionReference,
                                                               String notes,
                                                               MultipartFile file) throws IOException {
        InstallmentPlan plan = lockPlanAndVerifyGroup(groupId, planId);
        String user = requireNonBlankUser(actingUserId);
        if (!user.equalsIgnoreCase(plan.getFromUserId())) {
            throw new SecurityException("Only the debtor (" + plan.getFromUserId() + ") can submit payment for this plan.");
        }
        if (plan.getStatus() != InstallmentPlanStatus.ACTIVE) {
            throw new IllegalStateException("Plan #" + planId + " is not active.");
        }

        List<InstallmentScheduleItem> items = scheduleItemRepository.findByPlanIdOrderByInstallmentNumberAsc(plan.getId());
        for (InstallmentScheduleItem existing : items) {
            if (existing.getStatus() == InstallmentItemStatus.PENDING) {
                return submitInstallmentPayment(groupId, planId, existing.getId(), actingUserId,
                        requestedAmount, paymentDate, paymentMethod, transactionReference, notes, file);
            }
            if (existing.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION) {
                throw new IllegalStateException("A payment verification claim is already awaiting review on installment #"
                        + existing.getInstallmentNumber() + ".");
            }
        }

        BigDecimal authoritativeDebt = resolveOutstandingDebt(plan.getGroupId(), plan.getFromUserId(), plan.getToUserId());
        if (authoritativeDebt.signum() <= 0) {
            throw new IllegalStateException("This debt is already fully settled in the ledger.");
        }
        BigDecimal payAmount = (requestedAmount != null)
                ? requestedAmount.setScale(2, RoundingMode.HALF_UP)
                : authoritativeDebt;
        if (payAmount.signum() <= 0 || payAmount.compareTo(authoritativeDebt) > 0) {
            throw new IllegalArgumentException("Payment amount must be between ৳0.01 and current outstanding debt (৳"
                    + authoritativeDebt + ").");
        }

        int nextNumber = items.isEmpty() ? 1 : items.get(items.size() - 1).getInstallmentNumber() + 1;
        InstallmentScheduleItem extraItem = new InstallmentScheduleItem();
        extraItem.setPlan(plan);
        extraItem.setInstallmentNumber(nextNumber);
        extraItem.setDueDate(LocalDate.now());
        extraItem.setScheduledAmount(payAmount);
        extraItem.setPaidAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        extraItem.setStatus(InstallmentItemStatus.PENDING);
        InstallmentScheduleItem savedItem = scheduleItemRepository.saveAndFlush(extraItem);

        return submitInstallmentPayment(groupId, planId, savedItem.getId(), actingUserId,
                payAmount, paymentDate, paymentMethod, transactionReference, notes, file);
    }

    /**
     * Synchronizes Feature 13 state atomically inside PaymentVerificationService's transaction
     * whenever a verification claim is confirmed by the creditor or administrator.
     */
    @Override
    @Transactional
    public void onVerificationConfirmed(PaymentVerification verification) {
        if (verification == null || verification.getId() == null) {
            return;
        }
        if (verification.getStatus() != VerificationStatus.CONFIRMED
                && verification.getStatus() != VerificationStatus.RESOLVED_CONFIRMED) {
            return;
        }

        Long itemId = verification.getInstallmentItemId();
        InstallmentScheduleItem item = null;
        if (itemId != null) {
            item = scheduleItemRepository.findByIdForUpdate(itemId)
                    .orElseThrow(() -> new IllegalStateException("Linked installment item not found: #" + itemId));
        } else {
            item = scheduleItemRepository.findByLinkedVerificationId(verification.getId()).orElse(null);
        }

        if (item != null) {
            Long settlementId = verification.getLinkedSettlementId();
            if (item.getStatus() == InstallmentItemStatus.PAID
                    || item.getLinkedSettlementId() != null
                    || item.getSettledVerificationId() != null) {
                throw new IllegalStateException("Installment #" + item.getInstallmentNumber()
                        + " has already been settled and cannot be settled twice.");
            }
            if (settlementId != null && scheduleItemRepository.existsByLinkedSettlementId(settlementId)) {
                throw new IllegalStateException("Settlement #" + settlementId
                        + " is already linked to an installment item.");
            }
            if (scheduleItemRepository.existsBySettledVerificationId(verification.getId())) {
                throw new IllegalStateException("Verification #" + verification.getId()
                        + " has already settled an installment item.");
            }

            InstallmentPlan plan = planRepository.findByIdForUpdate(item.getPlan().getId())
                    .orElseThrow(() -> new IllegalStateException("Linked installment plan not found."));
            if (plan.getStatus() != InstallmentPlanStatus.ACTIVE) {
                throw new IllegalStateException("Cannot apply payment verification to an installment plan in status: "
                        + plan.getStatus() + ".");
            }

            BigDecimal paidAmount = verification.getAmount().setScale(2, RoundingMode.HALF_UP);
            BigDecimal remainingAfter = resolveOutstandingDebt(plan.getGroupId(), plan.getFromUserId(), plan.getToUserId());
            BigDecimal remainingBefore = remainingAfter.add(paidAmount).setScale(2, RoundingMode.HALF_UP);
            BigDecimal expectedForItem = item.getScheduledAmount().min(remainingBefore).setScale(2, RoundingMode.HALF_UP);
            if (paidAmount.compareTo(expectedForItem) < 0) {
                throw new IllegalStateException("Cannot mark installment #" + item.getInstallmentNumber()
                        + " as PAID: verified payment (৳" + paidAmount
                        + ") is less than the required scheduled amount (৳" + expectedForItem + ").");
            }

            item.setStatus(InstallmentItemStatus.PAID);
            item.setPaidAmount(paidAmount);
            item.setLinkedVerificationId(verification.getId());
            item.setSettledVerificationId(verification.getId());
            item.setLinkedSettlementId(settlementId);
            item.setSettledAt(LocalDateTime.now());
                        // Feature 17: on-time or late repayment, recorded once per installment item.
            boolean onTime = !LocalDate.now().isAfter(item.getDueDate());
            trustService.recordEvent(plan.getGroupId(), plan.getFromUserId(),
                    onTime ? TrustEventType.ON_TIME_REPAYMENT : TrustEventType.LATE_REPAYMENT,
                    "Installment #" + item.getInstallmentNumber() + " of plan #" + plan.getId()
                            + (onTime ? " was repaid on time" : " was repaid after its due date")
                            + " (due " + item.getDueDate() + ").",
                    "INSTALLMENT_ITEM", item.getId());
            scheduleItemRepository.save(item);

            reconcilePlanCompletion(plan);
            return;
        }

        // Standalone Feature 12 verification (no specific item): still check if an active plan's debt reached zero.
        String canonicalKey = buildCanonicalActivePlanKey(
                verification.getGroupId(), verification.getFromUserId(), verification.getToUserId());
        if (canonicalKey != null) {
            planRepository.findByActivePlanKey(canonicalKey).ifPresent(activePlan -> {
                InstallmentPlan locked = planRepository.findByIdForUpdate(activePlan.getId()).orElse(activePlan);
                if (locked.getStatus() == InstallmentPlanStatus.ACTIVE) {
                    reconcilePlanCompletion(locked);
                }
            });
        }
    }

    /**
     * Reverts a linked installment back to PENDING when a claim is rejected (balance remains unchanged).
     */
    @Override
    @Transactional
    public void onVerificationRejected(PaymentVerification verification) {
        if (verification == null || verification.getId() == null) {
            return;
        }
        Optional<InstallmentScheduleItem> itemOpt = verification.getInstallmentItemId() != null
                ? scheduleItemRepository.findByIdForUpdate(verification.getInstallmentItemId())
                : scheduleItemRepository.findByLinkedVerificationId(verification.getId());

        if (itemOpt.isPresent()) {
            InstallmentScheduleItem item = itemOpt.get();
            if (item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION
                    && Objects.equals(item.getLinkedVerificationId(), verification.getId())) {
                item.setStatus(InstallmentItemStatus.PENDING);
                scheduleItemRepository.save(item);
            }
        }
    }

    /**
     * Marks a linked installment as PENDING_VERIFICATION when a previously rejected claim is disputed.
     */
    @Override
    @Transactional
    public void onVerificationDisputed(PaymentVerification verification) {
        if (verification == null || verification.getId() == null) {
            return;
        }
        Optional<InstallmentScheduleItem> itemOpt = verification.getInstallmentItemId() != null
                ? scheduleItemRepository.findByIdForUpdate(verification.getInstallmentItemId())
                : scheduleItemRepository.findByLinkedVerificationId(verification.getId());

        if (itemOpt.isPresent()) {
            InstallmentScheduleItem item = itemOpt.get();
            if (item.getStatus() == InstallmentItemStatus.PENDING
                    && Objects.equals(item.getLinkedVerificationId(), verification.getId())) {
                item.setStatus(InstallmentItemStatus.PENDING_VERIFICATION);
                scheduleItemRepository.save(item);
            }
        }
    }

    /**
     * Recalculates authoritative remaining debt using DebtSimplificationService and marks
     * the plan COMPLETED only when the actual outstanding debt reaches zero.
     */
    @Transactional
    public InstallmentPlan reconcilePlanCompletion(InstallmentPlan plan) {
        if (plan.getStatus() != InstallmentPlanStatus.ACTIVE) {
            return plan;
        }
        BigDecimal remaining = resolveOutstandingDebt(plan.getGroupId(), plan.getFromUserId(), plan.getToUserId());
        if (remaining.signum() <= 0) {
            plan.setStatus(InstallmentPlanStatus.COMPLETED);
            plan.setActivePlanKey(null);
            plan.setCompletedAt(LocalDateTime.now());
                        // Feature 17: the plan is fully repaid. Recorded once per plan.
            trustService.recordEvent(plan.getGroupId(), plan.getFromUserId(),
                    TrustEventType.INSTALLMENT_COMPLETED,
                    "Installment plan #" + plan.getId() + " was fully repaid to " + plan.getToUserId() + ".",
                    "INSTALLMENT_PLAN", plan.getId());
            List<InstallmentScheduleItem> items = scheduleItemRepository.findByPlanIdOrderByInstallmentNumberAsc(plan.getId());
            List<InstallmentScheduleItem> updated = new ArrayList<>();
            for (InstallmentScheduleItem item : items) {
                if (item.getStatus() == InstallmentItemStatus.PENDING
                        || item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION) {
                    item.setStatus(InstallmentItemStatus.CANCELLED);
                    updated.add(item);
                }
            }
            if (!updated.isEmpty()) {
                scheduleItemRepository.saveAll(updated);
            }
            return planRepository.save(plan);
        }
        return plan;
    }

    /**
     * Reconciles active plans in a group (e.g., if debt was settled directly on /debts) and returns all plans.
     */
    @Transactional
    public List<InstallmentPlan> syncAndGetPlansForGroup(String groupId, String actingUserId) {
        String cleanGroupId = requireGroupId(groupId);
        requireGroupAccess(cleanGroupId, actingUserId);

        List<InstallmentPlan> plans = planRepository.findByGroupIdOrderByCreatedAtDesc(cleanGroupId);
        for (InstallmentPlan plan : plans) {
            if (plan.getStatus() == InstallmentPlanStatus.ACTIVE) {
                reconcilePlanCompletion(plan);
            }
        }
        return plans;
    }

    @Transactional(readOnly = true)
    public InstallmentPlan getPlanForGroup(String groupId, Long planId, String actingUserId) {
        String cleanGroupId = requireGroupId(groupId);
        requireGroupAccess(cleanGroupId, actingUserId);
        InstallmentPlan plan = planRepository.findById(planId)
                .orElseThrow(() -> new IllegalArgumentException("Installment plan not found: #" + planId));
        if (!plan.getGroupId().equalsIgnoreCase(cleanGroupId)) {
            throw new SecurityException("Access denied: installment plan #" + planId + " belongs to another group.");
        }
        return plan;
    }

    public List<InstallmentScheduleItem> getScheduleForPlan(Long planId) {
        return scheduleItemRepository.findByPlanIdOrderByInstallmentNumberAsc(planId);
    }

    public Map<Long, PaymentVerification> getLinkedVerifications(List<InstallmentScheduleItem> items) {
        Map<Long, PaymentVerification> map = new HashMap<>();
        for (InstallmentScheduleItem item : items) {
            if (item.getLinkedVerificationId() != null) {
                verificationRepository.findById(item.getLinkedVerificationId())
                        .ifPresent(pv -> map.put(item.getId(), pv));
            }
        }
        return map;
    }

    /**
     * Reconciles active plans in a group and converts them into presentation DTOs.
     */
    @Transactional
    public List<InstallmentPlanResponseDTO> getPlanDtosForGroup(String groupId, String actingUserId) {
        List<InstallmentPlan> plans = syncAndGetPlansForGroup(groupId, actingUserId);
        List<InstallmentPlanResponseDTO> dtos = new ArrayList<>();
        for (InstallmentPlan plan : plans) {
            dtos.add(toPlanDto(plan, actingUserId));
        }
        return dtos;
    }

    public InstallmentPlanResponseDTO toPlanDto(InstallmentPlan plan, String actingUserId) {
        List<InstallmentScheduleItem> items = getScheduleForPlan(plan.getId());
        Map<Long, PaymentVerification> verifications = getLinkedVerifications(items);
        BigDecimal remainingDebt = resolveOutstandingDebt(plan.getGroupId(), plan.getFromUserId(), plan.getToUserId());

        List<InstallmentScheduleItemDTO> itemDtos = new ArrayList<>();
        for (InstallmentScheduleItem item : items) {
            itemDtos.add(InstallmentScheduleItemDTO.fromEntity(
                    item, plan, verifications.get(item.getId()), actingUserId, remainingDebt));
        }
        return InstallmentPlanResponseDTO.fromEntity(plan, itemDtos, remainingDebt, actingUserId);
    }

    public BigDecimal resolveOutstandingDebt(String groupId, String fromUserId, String toUserId) {
        return resolveDebtRelationship(groupId, fromUserId, toUserId).outstandingDebt;
    }

    public static String buildCanonicalActivePlanKey(String groupId, String fromUserId, String toUserId) {
        if (groupId == null || fromUserId == null || toUserId == null) {
            return null;
        }
        return groupId.trim().toLowerCase(Locale.ROOT)
                + ":" + fromUserId.trim().toLowerCase(Locale.ROOT)
                + ":" + toUserId.trim().toLowerCase(Locale.ROOT);
    }

    // --- Internal Helpers ---

    private InstallmentPlan lockPlanAndVerifyGroup(String groupId, Long planId) {
        String cleanGroupId = requireGroupId(groupId);
        InstallmentPlan plan = planRepository.findByIdForUpdate(planId)
                .orElseThrow(() -> new IllegalArgumentException("Installment plan not found: #" + planId));
        if (!plan.getGroupId().equalsIgnoreCase(cleanGroupId)) {
            throw new SecurityException("Access denied: installment plan #" + planId + " does not belong to group " + cleanGroupId + ".");
        }
        return plan;
    }

    private void requireCreditorDecisionAuth(InstallmentPlan plan, String actingUserId, String actionName) {
        String user = requireNonBlankUser(actingUserId);
        if (user.equalsIgnoreCase(plan.getFromUserId())) {
            throw new SecurityException("Debtors cannot " + actionName + " their own installment plan request.");
        }
        if (!user.equalsIgnoreCase(plan.getToUserId())) {
            throw new SecurityException("Only the intended creditor (" + plan.getToUserId()
                    + ") can " + actionName + " this installment plan.");
        }
    }

    private List<String> resolveMembers(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return List.of();
        }
        String clean = groupId.trim();
        if (clean.equalsIgnoreCase(BillWorkspace.DEMO_GROUP_ID)) {
            return DEMO_MEMBERS;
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

    private void requireGroupAccess(String groupId, String actingUserId) {
        if (actingUserId == null || actingUserId.isBlank()) {
            throw new SecurityException("Access denied: anonymous users cannot access installment plans.");
        }
        String user = actingUserId.trim();
        if (groupId.equalsIgnoreCase(BillWorkspace.DEMO_GROUP_ID)) {
            if (authService != null && authService.isAdmin(user)) {
                return;
            }
            boolean inDemoMembers = DEMO_MEMBERS.stream().anyMatch(m -> m.equalsIgnoreCase(user));
            if (inDemoMembers) {
                return;
            }
            DebtOverview overview = debtService.getOverview(groupId, DEMO_MEMBERS);
            if (overview != null && overview.getBalances() != null) {
                boolean inLedger = overview.getBalances().stream().anyMatch(b -> b.getUserId().equalsIgnoreCase(user));
                if (inLedger) {
                    return;
                }
            }
            throw new SecurityException("Access denied: user '" + user + "' is not an authorized member of group " + groupId + ".");
        }
        if (groupId.startsWith("grp_")) {
            if (groupService == null) {
                throw new SecurityException("Access denied: group membership service unavailable for group " + groupId + ".");
            }
            AppGroup group = groupService.findByWorkspaceKey(groupId)
                    .orElseThrow(() -> new SecurityException("Access denied: group " + groupId + " does not exist."));
            List<AppGroupMember> members = groupService.getMembers(group.getId());
            boolean isMember = members.stream().anyMatch(m ->
                    user.equalsIgnoreCase(m.getMemberDisplayName()) || user.equalsIgnoreCase(m.getMemberUsername()));
            if (isMember) {
                return;
            }
            throw new SecurityException("Access denied: user '" + user + "' is not an authorized member of group " + groupId + ".");
        }
        if (groupId.startsWith("personal_")) {
            if (groupId.equalsIgnoreCase("personal_" + user.toLowerCase(Locale.ROOT))) {
                return;
            }
            if (userRepository != null) {
                Optional<AppUser> appUser = userRepository.findByDisplayNameIgnoreCase(user);
                if (appUser.isPresent() && groupId.equalsIgnoreCase("personal_" + appUser.get().getUsername())) {
                    return;
                }
            }
            throw new SecurityException("Access denied: user '" + user + "' is not authorized for workspace " + groupId + ".");
        }
        throw new SecurityException("Access denied: user '" + user + "' is not an authorized member of group " + groupId + ".");
    }

    private String requireGroupId(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            throw new IllegalArgumentException("Group ID is required.");
        }
        return groupId.trim();
    }

    private String requireNonBlankUser(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new SecurityException("Access denied: authenticated user is required.");
        }
        return userId.trim();
    }

    private DebtRelationship resolveDebtRelationship(String groupId, String fromUserId, String toUserId) {
        DebtOverview overview = debtService.getOverview(groupId, resolveMembers(groupId));
        BigDecimal owes = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal isOwed = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        String canonicalDebtor = fromUserId.trim();
        String canonicalCreditor = toUserId.trim();

        if (overview != null && overview.getBalances() != null) {
            for (MemberBalance b : overview.getBalances()) {
                if (b.getUserId().equalsIgnoreCase(canonicalDebtor)) {
                    canonicalDebtor = b.getUserId();
                    owes = b.isOwing() ? b.getAbsoluteBalance().setScale(2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                }
                if (b.getUserId().equalsIgnoreCase(canonicalCreditor)) {
                    canonicalCreditor = b.getUserId();
                    isOwed = b.isOwed() ? b.getAbsoluteBalance().setScale(2, RoundingMode.HALF_UP)
                            : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                }
            }
        }
        BigDecimal outstanding = owes.min(isOwed).max(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        return new DebtRelationship(canonicalDebtor, canonicalCreditor, outstanding);
    }

    private boolean isActivePlanConstraintViolation(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof org.hibernate.exception.ConstraintViolationException cve) {
                String constraint = cve.getConstraintName();
                if ("23505".equals(cve.getSQLState()) && constraint != null
                        && constraint.equalsIgnoreCase(InstallmentPlan.ACTIVE_PLAN_CONSTRAINT)) {
                    return true;
                }
            }
            if (current instanceof java.sql.SQLException sqlEx) {
                if ("23505".equals(sqlEx.getSQLState()) && sqlEx.getMessage() != null
                        && sqlEx.getMessage().toLowerCase(Locale.ROOT)
                        .contains(InstallmentPlan.ACTIVE_PLAN_CONSTRAINT.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private record DebtRelationship(String debtorId, String creditorId, BigDecimal outstandingDebt) {}
}
