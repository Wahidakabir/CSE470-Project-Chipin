package com.chipin.chipin.dto;

import com.chipin.chipin.model.OverdueStatus;
import com.chipin.chipin.model.ReminderTargetType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public class OverdueDebtViewDTO {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");

    private ReminderTargetType targetType;
    private Long targetId;
    private Long installmentPlanId;
    private Integer installmentNumber;

    private String groupId;
    private String fromUserId;
    private String toUserId;

    private BigDecimal originalAmount;
    private String originalAmountFormatted;
    private BigDecimal remainingAmount;
    private String remainingAmountFormatted;

    private LocalDate dueDate;
    private String dueDateFormatted;
    private OverdueStatus overdueStatus;
    private String overdueStatusName;
    private String statusBadgeClass;

    private long daysOverdue;
    private long daysUntilDue;
    private boolean governedByInstallmentPlan;
    private boolean canManageDueDate;
    private boolean hasPendingVerification;
    private String note;

    public OverdueDebtViewDTO() {}

    public static OverdueDebtViewDTO create(ReminderTargetType targetType,
                                            Long targetId,
                                            Long installmentPlanId,
                                            Integer installmentNumber,
                                            String groupId,
                                            String fromUserId,
                                            String toUserId,
                                            BigDecimal originalAmount,
                                            BigDecimal remainingAmount,
                                            LocalDate dueDate,
                                            OverdueStatus overdueStatus,
                                            long daysOverdue,
                                            long daysUntilDue,
                                            boolean governedByInstallmentPlan,
                                            boolean canManageDueDate,
                                            boolean hasPendingVerification,
                                            String note) {
        OverdueDebtViewDTO dto = new OverdueDebtViewDTO();
        dto.targetType = targetType;
        dto.targetId = targetId;
        dto.installmentPlanId = installmentPlanId;
        dto.installmentNumber = installmentNumber;
        dto.groupId = groupId;
        dto.fromUserId = fromUserId;
        dto.toUserId = toUserId;
        dto.originalAmount = scale2(originalAmount);
        dto.originalAmountFormatted = formatAmount(dto.originalAmount);
        dto.remainingAmount = scale2(remainingAmount);
        dto.remainingAmountFormatted = formatAmount(dto.remainingAmount);
        dto.dueDate = dueDate;
        dto.dueDateFormatted = dueDate != null ? dueDate.format(DATE_FMT) : "";
        dto.overdueStatus = overdueStatus;
        dto.overdueStatusName = overdueStatus != null ? overdueStatus.name() : "";
        dto.statusBadgeClass = badgeFor(overdueStatus);
        dto.daysOverdue = Math.max(0L, daysOverdue);
        dto.daysUntilDue = Math.max(0L, daysUntilDue);
        dto.governedByInstallmentPlan = governedByInstallmentPlan;
        dto.canManageDueDate = canManageDueDate;
        dto.hasPendingVerification = hasPendingVerification;
        dto.note = note;
        return dto;
    }

    private static BigDecimal scale2(BigDecimal val) {
        return val != null ? val.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    private static String formatAmount(BigDecimal val) {
        return "৳" + scale2(val).toPlainString();
    }

    private static String badgeFor(OverdueStatus status) {
        if (status == OverdueStatus.OVERDUE) {
            return "badge-danger";
        }
        if (status == OverdueStatus.DUE_TODAY || status == OverdueStatus.DUE_SOON) {
            return "badge-warning";
        }
        if (status == OverdueStatus.SETTLED) {
            return "badge-success";
        }
        return "badge-info";
    }

    public ReminderTargetType getTargetType() { return targetType; }
    public Long getTargetId() { return targetId; }
    public Long getInstallmentPlanId() { return installmentPlanId; }
    public Integer getInstallmentNumber() { return installmentNumber; }
    public String getGroupId() { return groupId; }
    public String getFromUserId() { return fromUserId; }
    public String getToUserId() { return toUserId; }
    public BigDecimal getOriginalAmount() { return originalAmount; }
    public String getOriginalAmountFormatted() { return originalAmountFormatted; }
    public BigDecimal getRemainingAmount() { return remainingAmount; }
    public String getRemainingAmountFormatted() { return remainingAmountFormatted; }
    public LocalDate getDueDate() { return dueDate; }
    public String getDueDateFormatted() { return dueDateFormatted; }
    public OverdueStatus getOverdueStatus() { return overdueStatus; }
    public String getOverdueStatusName() { return overdueStatusName; }
    public String getStatusBadgeClass() { return statusBadgeClass; }
    public long getDaysOverdue() { return daysOverdue; }
    public long getDaysUntilDue() { return daysUntilDue; }
    public boolean isGovernedByInstallmentPlan() { return governedByInstallmentPlan; }
    public boolean isCanManageDueDate() { return canManageDueDate; }
    public boolean isHasPendingVerification() { return hasPendingVerification; }
    public String getNote() { return note; }
}
