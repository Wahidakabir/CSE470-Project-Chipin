package com.chipin.chipin.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Entity representing a payment verification claim and audit trail (Feature 12).
 * Reconciles claims against the existing debt settlement ledger.
 */
@Entity
@Table(
    name = "payment_verifications",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_active_payment_verification",
            columnNames = {"active_claim_key"}
        )
    }
)
@Check(constraints = "amount > 0")
public class PaymentVerification {

    public static final String ACTIVE_CLAIM_CONSTRAINT = "uk_active_payment_verification";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String groupId;

    @Column(nullable = false)
    private String fromUserId; // Debtor claiming payment

    @Column(nullable = false)
    private String toUserId;   // Creditor expected to receive payment

    @Column(precision = 12, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(nullable = false)
    private LocalDate paymentDate;

    @Column(nullable = false)
    private String paymentMethod; // e.g. "bKash", "Nagad", "Bank Transfer", "Cash"

    @Column(length = 255)
    private String transactionReference; // e.g. TrxID

    @Column(length = 255)
    private String notes;

    // Secure evidence metadata (stored on disk outside public static serving)
    private String originalFileName;
    private String storedFileName;
    private String fileType; // "IMAGE" or "PDF"

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private VerificationStatus status;

    @Column(length = 255)
    private String rejectionReason;

    @Column(length = 255)
    private String disputeReason;

    @Column(length = 255)
    private String adminNote;
    private String reviewedByAdminId;

    private Long linkedSettlementId; // Links to DebtSettlement.id once confirmed

    @Column(name = "installment_item_id")
    private Long installmentItemId; // Optional link to Feature 13 InstallmentScheduleItem.id

    @Column(name = "file_sha256", length = 64)
    private String fileSha256; // SHA-256 of the uploaded evidence bytes; empty for claims made before Feature 18 part 2

    /**
     * Managed unique active key. Populated when status is PENDING or DISPUTED:
     * groupId + ":" + fromUserId + ":" + toUserId.
     * Cleared to null when status transitions to CONFIRMED, REJECTED, or RESOLVED_*.
     */
    @Column(name = "active_claim_key")
    private String activeClaimKey;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime verifiedAt;
    private LocalDateTime resolvedAt;

    public PaymentVerification() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }

    public String getFromUserId() { return fromUserId; }
    public void setFromUserId(String fromUserId) { this.fromUserId = fromUserId; }

    public String getToUserId() { return toUserId; }
    public void setToUserId(String toUserId) { this.toUserId = toUserId; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getPaymentDate() { return paymentDate; }
    public void setPaymentDate(LocalDate paymentDate) { this.paymentDate = paymentDate; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getTransactionReference() { return transactionReference; }
    public void setTransactionReference(String transactionReference) { this.transactionReference = transactionReference; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public String getOriginalFileName() { return originalFileName; }
    public void setOriginalFileName(String originalFileName) { this.originalFileName = originalFileName; }

    public String getStoredFileName() { return storedFileName; }
    public void setStoredFileName(String storedFileName) { this.storedFileName = storedFileName; }

    public String getFileType() { return fileType; }
    public void setFileType(String fileType) { this.fileType = fileType; }

    public VerificationStatus getStatus() { return status; }
    public void setStatus(VerificationStatus status) { this.status = status; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }

    public String getDisputeReason() { return disputeReason; }
    public void setDisputeReason(String disputeReason) { this.disputeReason = disputeReason; }

    public String getAdminNote() { return adminNote; }
    public void setAdminNote(String adminNote) { this.adminNote = adminNote; }

    public String getReviewedByAdminId() { return reviewedByAdminId; }
    public void setReviewedByAdminId(String reviewedByAdminId) { this.reviewedByAdminId = reviewedByAdminId; }

    public Long getLinkedSettlementId() { return linkedSettlementId; }
    public void setLinkedSettlementId(Long linkedSettlementId) { this.linkedSettlementId = linkedSettlementId; }

    public Long getInstallmentItemId() { return installmentItemId; }
    public void setInstallmentItemId(Long installmentItemId) { this.installmentItemId = installmentItemId; }

    public String getActiveClaimKey() { return activeClaimKey; }
    public void setActiveClaimKey(String activeClaimKey) { this.activeClaimKey = activeClaimKey; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getVerifiedAt() { return verifiedAt; }
    public void setVerifiedAt(LocalDateTime verifiedAt) { this.verifiedAt = verifiedAt; }

    public LocalDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(LocalDateTime resolvedAt) { this.resolvedAt = resolvedAt; }

    public String getFileSha256() { return fileSha256; }
    public void setFileSha256(String fileSha256) { this.fileSha256 = fileSha256; }
    
}
