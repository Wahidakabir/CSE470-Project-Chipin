package com.chipin.chipin.dto;

import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.VerificationStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class PaymentVerificationResponseDTO {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private Long id;
    private String groupId;
    private String fromUserId;
    private String toUserId;
    private BigDecimal amount;
    private String amountFormatted;

    private LocalDate paymentDate;
    private String paymentDateFormatted;
    private String paymentMethod;
    private String transactionReference;
    private String notes;

    private String originalFileName;
    private String storedFileName;
    private String fileType;

    private VerificationStatus status;
    private String statusName;
    private String statusBadgeClass;

    private String rejectionReason;
    private String disputeReason;
    private String adminNote;
    private String reviewedByAdminId;
    private Long linkedSettlementId;
    private Long installmentItemId;

    private LocalDateTime createdAt;
    private String createdAtFormatted;
    private LocalDateTime verifiedAt;
    private String verifiedAtFormatted;
    private LocalDateTime resolvedAt;
    private String resolvedAtFormatted;

    // UI action flags precomputed for presentation
    private boolean canConfirm;
    private boolean canReject;
    private boolean canDispute;
    private boolean canAdminResolve;

    public PaymentVerificationResponseDTO() {}

    public static PaymentVerificationResponseDTO fromEntity(PaymentVerification pv) {
        return fromEntity(pv, null, false);
    }

    public static PaymentVerificationResponseDTO fromEntity(PaymentVerification pv, String currentUser, boolean isAdmin) {
        if (pv == null) return null;

        PaymentVerificationResponseDTO dto = new PaymentVerificationResponseDTO();
        dto.id = pv.getId();
        dto.groupId = pv.getGroupId();
        dto.fromUserId = pv.getFromUserId();
        dto.toUserId = pv.getToUserId();
        dto.amount = pv.getAmount();
        dto.amountFormatted = pv.getAmount() != null ? "৳" + pv.getAmount().toPlainString() : "৳0.00";

        dto.paymentDate = pv.getPaymentDate();
        dto.paymentDateFormatted = pv.getPaymentDate() != null ? pv.getPaymentDate().format(DATE_FMT) : "";
        dto.paymentMethod = pv.getPaymentMethod();
        dto.transactionReference = pv.getTransactionReference();
        dto.notes = pv.getNotes();

        dto.originalFileName = pv.getOriginalFileName();
        dto.storedFileName = pv.getStoredFileName();
        dto.fileType = pv.getFileType();

        dto.status = pv.getStatus();
        dto.statusName = pv.getStatus() != null ? pv.getStatus().name() : "";

        // Status badge class calculation in DTO layer (not in Thymeleaf)
        if (pv.getStatus() == VerificationStatus.PENDING) {
            dto.statusBadgeClass = "badge-warning";
        } else if (pv.getStatus() == VerificationStatus.CONFIRMED || pv.getStatus() == VerificationStatus.RESOLVED_CONFIRMED) {
            dto.statusBadgeClass = "badge-success";
        } else if (pv.getStatus() == VerificationStatus.REJECTED || pv.getStatus() == VerificationStatus.RESOLVED_REJECTED) {
            dto.statusBadgeClass = "badge-danger";
        } else if (pv.getStatus() == VerificationStatus.DISPUTED) {
            dto.statusBadgeClass = "badge-info";
        } else {
            dto.statusBadgeClass = "badge-secondary";
        }

        dto.rejectionReason = pv.getRejectionReason();
        dto.disputeReason = pv.getDisputeReason();
        dto.adminNote = pv.getAdminNote();
        dto.reviewedByAdminId = pv.getReviewedByAdminId();
        dto.linkedSettlementId = pv.getLinkedSettlementId();
        dto.installmentItemId = pv.getInstallmentItemId();

        dto.createdAt = pv.getCreatedAt();
        dto.createdAtFormatted = pv.getCreatedAt() != null ? pv.getCreatedAt().format(TIME_FMT) : "";
        dto.verifiedAt = pv.getVerifiedAt();
        dto.verifiedAtFormatted = pv.getVerifiedAt() != null ? pv.getVerifiedAt().format(TIME_FMT) : "";
        dto.resolvedAt = pv.getResolvedAt();
        dto.resolvedAtFormatted = pv.getResolvedAt() != null ? pv.getResolvedAt().format(TIME_FMT) : "";

        // Precompute UI action permissions
        if (currentUser != null) {
            String user = currentUser.trim();
            dto.canConfirm = (pv.getStatus() == VerificationStatus.PENDING && user.equalsIgnoreCase(pv.getToUserId()));
            dto.canReject = (pv.getStatus() == VerificationStatus.PENDING && user.equalsIgnoreCase(pv.getToUserId()));
            dto.canDispute = (pv.getStatus() == VerificationStatus.REJECTED && user.equalsIgnoreCase(pv.getFromUserId()));
            dto.canAdminResolve = (pv.getStatus() == VerificationStatus.DISPUTED && isAdmin);
        }

        return dto;
    }

    public Long getId() { return id; }
    public String getGroupId() { return groupId; }
    public String getFromUserId() { return fromUserId; }
    public String getToUserId() { return toUserId; }
    public BigDecimal getAmount() { return amount; }
    public String getAmountFormatted() { return amountFormatted; }
    public LocalDate getPaymentDate() { return paymentDate; }
    public String getPaymentDateFormatted() { return paymentDateFormatted; }
    public String getPaymentMethod() { return paymentMethod; }
    public String getTransactionReference() { return transactionReference; }
    public String getNotes() { return notes; }
    public String getOriginalFileName() { return originalFileName; }
    public String getStoredFileName() { return storedFileName; }
    public String getFileType() { return fileType; }
    public VerificationStatus getStatus() { return status; }
    public String getStatusName() { return statusName; }
    public String getStatusBadgeClass() { return statusBadgeClass; }
    public String getRejectionReason() { return rejectionReason; }
    public String getDisputeReason() { return disputeReason; }
    public String getAdminNote() { return adminNote; }
    public String getReviewedByAdminId() { return reviewedByAdminId; }
    public Long getLinkedSettlementId() { return linkedSettlementId; }
    public Long getInstallmentItemId() { return installmentItemId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public String getCreatedAtFormatted() { return createdAtFormatted; }
    public LocalDateTime getVerifiedAt() { return verifiedAt; }
    public String getVerifiedAtFormatted() { return verifiedAtFormatted; }
    public LocalDateTime getResolvedAt() { return resolvedAt; }
    public String getResolvedAtFormatted() { return resolvedAtFormatted; }
    public boolean isCanConfirm() { return canConfirm; }
    public boolean isCanReject() { return canReject; }
    public boolean isCanDispute() { return canDispute; }
    public boolean isCanAdminResolve() { return canAdminResolve; }
}
