package com.chipin.chipin.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Entity representing an installment-based debt repayment plan (Feature 13).
 * Linked to a debtor-creditor relationship in a group and synchronized with
 * Feature 1 (DebtSimplificationService) and Feature 12 (PaymentVerificationService).
 */
@Entity
@Table(
    name = "installment_plans",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_active_installment_plan",
            columnNames = {"active_plan_key"}
        )
    },
    indexes = {
        @Index(name = "idx_installment_plan_group_created", columnList = "groupId, createdAt"),
        @Index(name = "idx_installment_plan_group_status", columnList = "groupId, status")
    }
)
@Check(constraints = "total_debt_snapshot > 0 AND proposed_installment_amount > 0")
public class InstallmentPlan {

    public static final String ACTIVE_PLAN_CONSTRAINT = "uk_active_installment_plan";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String groupId;

    @Column(nullable = false)
    private String fromUserId; // Debtor

    @Column(nullable = false)
    private String toUserId;   // Creditor

    @Column(nullable = false)
    private String requestedByUserId;

    @Column(name = "total_debt_snapshot", precision = 12, scale = 2, nullable = false)
    private BigDecimal totalDebtSnapshot;

    @Column(name = "proposed_installment_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal proposedInstallmentAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InstallmentFrequency frequency;

    @Column(nullable = false)
    private LocalDate firstDueDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InstallmentPlanStatus status;

    @Column(length = 255)
    private String note;

    private String decisionByUserId;

    @Column(length = 255)
    private String decisionNote;

    private LocalDateTime decidedAt;

    /**
     * Managed unique key populated only while status is PENDING_APPROVAL or ACTIVE:
     * groupId + ":" + fromUserId + ":" + toUserId (trimmed, Locale.ROOT lowercased).
     * Cleared to null when REJECTED, COMPLETED, or CANCELLED.
     */
    @Column(name = "active_plan_key")
    private String activePlanKey;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    private LocalDateTime completedAt;

    public InstallmentPlan() {}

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

    public String getRequestedByUserId() { return requestedByUserId; }
    public void setRequestedByUserId(String requestedByUserId) { this.requestedByUserId = requestedByUserId; }

    public BigDecimal getTotalDebtSnapshot() { return totalDebtSnapshot; }
    public void setTotalDebtSnapshot(BigDecimal totalDebtSnapshot) { this.totalDebtSnapshot = totalDebtSnapshot; }

    public BigDecimal getProposedInstallmentAmount() { return proposedInstallmentAmount; }
    public void setProposedInstallmentAmount(BigDecimal proposedInstallmentAmount) {
        this.proposedInstallmentAmount = proposedInstallmentAmount;
    }

    public InstallmentFrequency getFrequency() { return frequency; }
    public void setFrequency(InstallmentFrequency frequency) { this.frequency = frequency; }

    public LocalDate getFirstDueDate() { return firstDueDate; }
    public void setFirstDueDate(LocalDate firstDueDate) { this.firstDueDate = firstDueDate; }

    public InstallmentPlanStatus getStatus() { return status; }
    public void setStatus(InstallmentPlanStatus status) { this.status = status; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public String getDecisionByUserId() { return decisionByUserId; }
    public void setDecisionByUserId(String decisionByUserId) { this.decisionByUserId = decisionByUserId; }

    public String getDecisionNote() { return decisionNote; }
    public void setDecisionNote(String decisionNote) { this.decisionNote = decisionNote; }

    public LocalDateTime getDecidedAt() { return decidedAt; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }

    public String getActivePlanKey() { return activePlanKey; }
    public void setActivePlanKey(String activePlanKey) { this.activePlanKey = activePlanKey; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
}
