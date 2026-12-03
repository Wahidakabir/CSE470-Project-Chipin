package com.chipin.chipin.dto;

import com.chipin.chipin.model.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class InstallmentScheduleItemDTO {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private Long id;
    private Long planId;
    private int installmentNumber;
    private LocalDate dueDate;
    private String dueDateFormatted;
    private BigDecimal scheduledAmount;
    private String scheduledAmountFormatted;
    private BigDecimal paidAmount;
    private String paidAmountFormatted;
    private InstallmentItemStatus status;
    private String statusName;
    private String statusBadgeClass;

    private Long linkedVerificationId;
    private VerificationStatus linkedVerificationStatus;
    private String linkedVerificationStatusName;
    private String linkedVerificationNote;

    private Long linkedSettlementId;
    private LocalDateTime settledAt;
    private String settledAtFormatted;

    private boolean canPay;
    private boolean canReviewVerification;
    private boolean hasPendingVerification;

    public InstallmentScheduleItemDTO() {}

    public static InstallmentScheduleItemDTO fromEntity(InstallmentScheduleItem item,
                                                        InstallmentPlan plan,
                                                        PaymentVerification linkedPv,
                                                        String currentUser,
                                                        BigDecimal authoritativeRemainingDebt) {
        InstallmentScheduleItemDTO dto = new InstallmentScheduleItemDTO();
        dto.id = item.getId();
        dto.planId = plan.getId();
        dto.installmentNumber = item.getInstallmentNumber();
        dto.dueDate = item.getDueDate();
        dto.dueDateFormatted = item.getDueDate() != null ? item.getDueDate().format(DATE_FMT) : "";
        dto.scheduledAmount = item.getScheduledAmount();
        dto.scheduledAmountFormatted = item.getScheduledAmount() != null ? "৳" + item.getScheduledAmount().toPlainString() : "৳0.00";
        dto.paidAmount = item.getPaidAmount();
        dto.paidAmountFormatted = item.getPaidAmount() != null ? "৳" + item.getPaidAmount().toPlainString() : "৳0.00";
        dto.status = item.getStatus();
        dto.statusName = item.getStatus() != null ? item.getStatus().name() : "";

        if (item.getStatus() == InstallmentItemStatus.PAID) {
            dto.statusBadgeClass = "badge-success";
        } else if (item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION) {
            dto.statusBadgeClass = "badge-info";
        } else if (item.getStatus() == InstallmentItemStatus.PENDING) {
            dto.statusBadgeClass = "badge-warning";
        } else {
            dto.statusBadgeClass = "badge-secondary";
        }

        dto.linkedVerificationId = item.getLinkedVerificationId();
        if (linkedPv != null) {
            dto.linkedVerificationStatus = linkedPv.getStatus();
            dto.linkedVerificationStatusName = linkedPv.getStatus() != null ? linkedPv.getStatus().name() : "";
            dto.linkedVerificationNote = linkedPv.getRejectionReason() != null
                    ? linkedPv.getRejectionReason()
                    : linkedPv.getAdminNote();
        }
        dto.linkedSettlementId = item.getLinkedSettlementId();
        dto.settledAt = item.getSettledAt();
        dto.settledAtFormatted = item.getSettledAt() != null ? item.getSettledAt().format(TIME_FMT) : "";

        dto.hasPendingVerification = item.getStatus() == InstallmentItemStatus.PENDING_VERIFICATION;
        if (currentUser != null) {
            String user = currentUser.trim();
            boolean isDebtor = user.equalsIgnoreCase(plan.getFromUserId());
            boolean isCreditor = user.equalsIgnoreCase(plan.getToUserId());
            dto.canPay = isDebtor
                    && plan.getStatus() == InstallmentPlanStatus.ACTIVE
                    && item.getStatus() == InstallmentItemStatus.PENDING
                    && authoritativeRemainingDebt != null
                    && authoritativeRemainingDebt.signum() > 0;
            dto.canReviewVerification = isCreditor
                    && linkedPv != null
                    && linkedPv.getStatus() == VerificationStatus.PENDING;
        }
        return dto;
    }

    public Long getId() { return id; }
    public Long getPlanId() { return planId; }
    public int getInstallmentNumber() { return installmentNumber; }
    public LocalDate getDueDate() { return dueDate; }
    public String getDueDateFormatted() { return dueDateFormatted; }
    public BigDecimal getScheduledAmount() { return scheduledAmount; }
    public String getScheduledAmountFormatted() { return scheduledAmountFormatted; }
    public BigDecimal getPaidAmount() { return paidAmount; }
    public String getPaidAmountFormatted() { return paidAmountFormatted; }
    public InstallmentItemStatus getStatus() { return status; }
    public String getStatusName() { return statusName; }
    public String getStatusBadgeClass() { return statusBadgeClass; }
    public Long getLinkedVerificationId() { return linkedVerificationId; }
    public VerificationStatus getLinkedVerificationStatus() { return linkedVerificationStatus; }
    public String getLinkedVerificationStatusName() { return linkedVerificationStatusName; }
    public String getLinkedVerificationNote() { return linkedVerificationNote; }
    public Long getLinkedSettlementId() { return linkedSettlementId; }
    public LocalDateTime getSettledAt() { return settledAt; }
    public String getSettledAtFormatted() { return settledAtFormatted; }
    public boolean isCanPay() { return canPay; }
    public boolean isCanReviewVerification() { return canReviewVerification; }
    public boolean isHasPendingVerification() { return hasPendingVerification; }
}
