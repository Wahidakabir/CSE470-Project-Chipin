package com.chipin.chipin.dto;

import com.chipin.chipin.model.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public class InstallmentPlanResponseDTO {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private Long id;
    private String groupId;
    private String fromUserId;
    private String toUserId;
    private String requestedByUserId;
    private BigDecimal totalDebtSnapshot;
    private String totalDebtFormatted;
    private BigDecimal proposedInstallmentAmount;
    private String proposedInstallmentFormatted;
    private BigDecimal verifiedPaidTotal;
    private String verifiedPaidFormatted;
    private BigDecimal remainingBalance;
    private String remainingBalanceFormatted;

    private InstallmentFrequency frequency;
    private String frequencyName;
    private LocalDate firstDueDate;
    private String firstDueDateFormatted;
    private InstallmentPlanStatus status;
    private String statusName;
    private String statusBadgeClass;

    private String note;
    private String decisionByUserId;
    private String decisionNote;
    private LocalDateTime decidedAt;
    private String decidedAtFormatted;
    private LocalDateTime createdAt;
    private String createdAtFormatted;
    private LocalDateTime completedAt;
    private String completedAtFormatted;

    private int paidInstallmentsCount;
    private int totalInstallmentsCount;
    private boolean extraDebtRemaining;

    private boolean canApprove;
    private boolean canReject;
    private boolean canCancel;
    private boolean canSubmitExtraPayment;

    private List<InstallmentScheduleItemDTO> scheduleItems;

    public InstallmentPlanResponseDTO() {}

    public static InstallmentPlanResponseDTO fromEntity(InstallmentPlan plan,
                                                        List<InstallmentScheduleItemDTO> itemDtos,
                                                        BigDecimal authoritativeLedgerDebt,
                                                        String currentUser) {
        InstallmentPlanResponseDTO dto = new InstallmentPlanResponseDTO();
        dto.id = plan.getId();
        dto.groupId = plan.getGroupId();
        dto.fromUserId = plan.getFromUserId();
        dto.toUserId = plan.getToUserId();
        dto.requestedByUserId = plan.getRequestedByUserId();
        dto.totalDebtSnapshot = plan.getTotalDebtSnapshot();
        dto.totalDebtFormatted = formatAmount(plan.getTotalDebtSnapshot());
        dto.proposedInstallmentAmount = plan.getProposedInstallmentAmount();
        dto.proposedInstallmentFormatted = formatAmount(plan.getProposedInstallmentAmount());

        BigDecimal paidSum = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        int paidCount = 0;
        boolean hasPendingItem = false;
        boolean hasInFlight = false;
        for (InstallmentScheduleItemDTO item : itemDtos) {
            if (item.getStatus() == InstallmentItemStatus.PAID && item.getPaidAmount() != null) {
                paidSum = paidSum.add(item.getPaidAmount());
                paidCount++;
            } else if (item.getStatus() == InstallmentItemStatus.PENDING) {
                hasPendingItem = true;
            } else if (item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION) {
                hasInFlight = true;
            }
        }
        dto.verifiedPaidTotal = paidSum.setScale(2, RoundingMode.HALF_UP);
        dto.verifiedPaidFormatted = formatAmount(dto.verifiedPaidTotal);

        BigDecimal effectiveRemaining = (plan.getStatus() == InstallmentPlanStatus.COMPLETED)
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : (authoritativeLedgerDebt != null
                        ? authoritativeLedgerDebt.setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));

        dto.remainingBalance = effectiveRemaining;
        dto.remainingBalanceFormatted = formatAmount(effectiveRemaining);

        dto.frequency = plan.getFrequency();
        dto.frequencyName = plan.getFrequency() != null ? plan.getFrequency().name() : "";
        dto.firstDueDate = plan.getFirstDueDate();
        dto.firstDueDateFormatted = plan.getFirstDueDate() != null ? plan.getFirstDueDate().format(DATE_FMT) : "";
        dto.status = plan.getStatus();
        dto.statusName = plan.getStatus() != null ? plan.getStatus().name() : "";

        if (plan.getStatus() == InstallmentPlanStatus.COMPLETED) {
            dto.statusBadgeClass = "badge-success";
        } else if (plan.getStatus() == InstallmentPlanStatus.ACTIVE) {
            dto.statusBadgeClass = "badge-info";
        } else if (plan.getStatus() == InstallmentPlanStatus.PENDING_APPROVAL) {
            dto.statusBadgeClass = "badge-warning";
        } else if (plan.getStatus() == InstallmentPlanStatus.REJECTED) {
            dto.statusBadgeClass = "badge-danger";
        } else {
            dto.statusBadgeClass = "badge-secondary";
        }

        dto.note = plan.getNote();
        dto.decisionByUserId = plan.getDecisionByUserId();
        dto.decisionNote = plan.getDecisionNote();
        dto.decidedAt = plan.getDecidedAt();
        dto.decidedAtFormatted = plan.getDecidedAt() != null ? plan.getDecidedAt().format(TIME_FMT) : "";
        dto.createdAt = plan.getCreatedAt();
        dto.createdAtFormatted = plan.getCreatedAt() != null ? plan.getCreatedAt().format(TIME_FMT) : "";
        dto.completedAt = plan.getCompletedAt();
        dto.completedAtFormatted = plan.getCompletedAt() != null ? plan.getCompletedAt().format(TIME_FMT) : "";

        dto.paidInstallmentsCount = paidCount;
        dto.totalInstallmentsCount = itemDtos.size();
        dto.extraDebtRemaining = plan.getStatus() == InstallmentPlanStatus.ACTIVE
                && !hasPendingItem
                && !hasInFlight
                && effectiveRemaining.signum() > 0;
        dto.scheduleItems = itemDtos;

        if (currentUser != null) {
            String user = currentUser.trim();
            boolean isDebtor = user.equalsIgnoreCase(plan.getFromUserId());
            boolean isCreditor = user.equalsIgnoreCase(plan.getToUserId());
            dto.canApprove = isCreditor && plan.getStatus() == InstallmentPlanStatus.PENDING_APPROVAL;
            dto.canReject = isCreditor && plan.getStatus() == InstallmentPlanStatus.PENDING_APPROVAL;
            dto.canCancel = (isDebtor || isCreditor)
                    && (plan.getStatus() == InstallmentPlanStatus.PENDING_APPROVAL
                        || (plan.getStatus() == InstallmentPlanStatus.ACTIVE && !hasInFlight));
            dto.canSubmitExtraPayment = isDebtor && dto.extraDebtRemaining;
        }
        return dto;
    }

    private static String formatAmount(BigDecimal value) {
        return value != null ? "৳" + value.setScale(2, RoundingMode.HALF_UP).toPlainString() : "৳0.00";
    }

    public Long getId() { return id; }
    public String getGroupId() { return groupId; }
    public String getFromUserId() { return fromUserId; }
    public String getToUserId() { return toUserId; }
    public String getRequestedByUserId() { return requestedByUserId; }
    public BigDecimal getTotalDebtSnapshot() { return totalDebtSnapshot; }
    public String getTotalDebtFormatted() { return totalDebtFormatted; }
    public BigDecimal getProposedInstallmentAmount() { return proposedInstallmentAmount; }
    public String getProposedInstallmentFormatted() { return proposedInstallmentFormatted; }
    public BigDecimal getVerifiedPaidTotal() { return verifiedPaidTotal; }
    public String getVerifiedPaidFormatted() { return verifiedPaidFormatted; }
    public BigDecimal getRemainingBalance() { return remainingBalance; }
    public String getRemainingBalanceFormatted() { return remainingBalanceFormatted; }
    public InstallmentFrequency getFrequency() { return frequency; }
    public String getFrequencyName() { return frequencyName; }
    public LocalDate getFirstDueDate() { return firstDueDate; }
    public String getFirstDueDateFormatted() { return firstDueDateFormatted; }
    public InstallmentPlanStatus getStatus() { return status; }
    public String getStatusName() { return statusName; }
    public String getStatusBadgeClass() { return statusBadgeClass; }
    public String getNote() { return note; }
    public String getDecisionByUserId() { return decisionByUserId; }
    public String getDecisionNote() { return decisionNote; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
    public String getDecidedAtFormatted() { return decidedAtFormatted; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public String getCreatedAtFormatted() { return createdAtFormatted; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public String getCompletedAtFormatted() { return completedAtFormatted; }
    public int getPaidInstallmentsCount() { return paidInstallmentsCount; }
    public int getTotalInstallmentsCount() { return totalInstallmentsCount; }
    public boolean isExtraDebtRemaining() { return extraDebtRemaining; }
    public boolean isCanApprove() { return canApprove; }
    public boolean isCanReject() { return canReject; }
    public boolean isCanCancel() { return canCancel; }
    public boolean isCanSubmitExtraPayment() { return canSubmitExtraPayment; }
    public List<InstallmentScheduleItemDTO> getScheduleItems() { return scheduleItems; }
}
