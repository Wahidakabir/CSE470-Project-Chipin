package com.chipin.chipin.model;

import jakarta.persistence.*;
import org.hibernate.annotations.Check;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Individual scheduled installment belonging to an approved InstallmentPlan (Feature 13).
 */
@Entity
@Table(
    name = "installment_schedule_items",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_installment_plan_number",
            columnNames = {"plan_id", "installment_number"}
        ),
        @UniqueConstraint(
            name = "uk_installment_item_settlement",
            columnNames = {"linked_settlement_id"}
        ),
        @UniqueConstraint(
            name = "uk_installment_item_settled_verification",
            columnNames = {"settled_verification_id"}
        )
    },
    indexes = {
        @Index(name = "idx_installment_item_plan", columnList = "plan_id"),
        @Index(name = "idx_installment_item_verification", columnList = "linked_verification_id")
    }
)
@Check(constraints = "installment_number > 0 AND scheduled_amount > 0 AND paid_amount >= 0")
public class InstallmentScheduleItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
        name = "plan_id",
        nullable = false,
        foreignKey = @ForeignKey(name = "fk_installment_schedule_plan")
    )
    private InstallmentPlan plan;

    @Column(name = "installment_number", nullable = false)
    private int installmentNumber;

    @Column(nullable = false)
    private LocalDate dueDate;

    @Column(name = "scheduled_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal scheduledAmount;

    @Column(name = "paid_amount", precision = 12, scale = 2, nullable = false)
    private BigDecimal paidAmount = BigDecimal.ZERO.setScale(2);

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InstallmentItemStatus status;

    /**
     * Most recent PaymentVerification submitted for this installment (PENDING, DISPUTED, REJECTED, or CONFIRMED).
     */
    @Column(name = "linked_verification_id")
    private Long linkedVerificationId;

    /**
     * Verification ID that actually confirmed/settled this installment (unique across items).
     */
    @Column(name = "settled_verification_id")
    private Long settledVerificationId;

    /**
     * DebtSettlement ID created on confirmation (unique across items).
     */
    @Column(name = "linked_settlement_id")
    private Long linkedSettlementId;

    private LocalDateTime settledAt;

    public InstallmentScheduleItem() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public InstallmentPlan getPlan() { return plan; }
    public void setPlan(InstallmentPlan plan) { this.plan = plan; }

    public int getInstallmentNumber() { return installmentNumber; }
    public void setInstallmentNumber(int installmentNumber) { this.installmentNumber = installmentNumber; }

    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }

    public BigDecimal getScheduledAmount() { return scheduledAmount; }
    public void setScheduledAmount(BigDecimal scheduledAmount) { this.scheduledAmount = scheduledAmount; }

    public BigDecimal getPaidAmount() { return paidAmount; }
    public void setPaidAmount(BigDecimal paidAmount) { this.paidAmount = paidAmount; }

    public InstallmentItemStatus getStatus() { return status; }
    public void setStatus(InstallmentItemStatus status) { this.status = status; }

    public Long getLinkedVerificationId() { return linkedVerificationId; }
    public void setLinkedVerificationId(Long linkedVerificationId) { this.linkedVerificationId = linkedVerificationId; }

    public Long getSettledVerificationId() { return settledVerificationId; }
    public void setSettledVerificationId(Long settledVerificationId) { this.settledVerificationId = settledVerificationId; }

    public Long getLinkedSettlementId() { return linkedSettlementId; }
    public void setLinkedSettlementId(Long linkedSettlementId) { this.linkedSettlementId = linkedSettlementId; }

    public LocalDateTime getSettledAt() { return settledAt; }
    public void setSettledAt(LocalDateTime settledAt) { this.settledAt = settledAt; }
}
