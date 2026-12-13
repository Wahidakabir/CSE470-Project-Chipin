package com.chipin.chipin.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Authoritative due-date assignment for an active debtor-creditor relationship (Feature 14).
 * Managed via a canonical active pair key so a settled debt closes cleanly without inheriting
 * stale deadlines when new group debts arise later.
 */
@Entity
@Table(
    name = "debt_due_dates",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_active_debt_due_date_pair",
            columnNames = {"active_pair_key"}
        )
    },
    indexes = {
        @Index(name = "idx_debt_due_date_group_status", columnList = "groupId, status"),
        @Index(name = "idx_debt_due_date_due_date", columnList = "dueDate")
    },
    check = {
        @CheckConstraint(name = "chk_debt_due_date_original_positive", constraint = "original_debt_snapshot > 0")
    }
)
public class DebtDueDate {

    public static final String ACTIVE_PAIR_CONSTRAINT = "uk_active_debt_due_date_pair";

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
    private LocalDate dueDate;

    @Column(name = "original_debt_snapshot", precision = 12, scale = 2, nullable = false)
    private BigDecimal originalDebtSnapshot;

    @Column(nullable = false)
    private String assignedByUserId;

    @Column(length = 255)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DueDateStatus status;

    /**
     * Canonical unique key populated while status is ACTIVE:
     * groupId + ":" + fromUserId + ":" + toUserId (trimmed, Locale.ROOT lowercased).
     * Cleared to null when status transitions to SETTLED.
     */
    @Column(name = "active_pair_key")
    private String activePairKey;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    private LocalDateTime settledAt;

    public DebtDueDate() {}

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

    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }

    public BigDecimal getOriginalDebtSnapshot() { return originalDebtSnapshot; }
    public void setOriginalDebtSnapshot(BigDecimal originalDebtSnapshot) {
        this.originalDebtSnapshot = originalDebtSnapshot;
    }

    public String getAssignedByUserId() { return assignedByUserId; }
    public void setAssignedByUserId(String assignedByUserId) { this.assignedByUserId = assignedByUserId; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public DueDateStatus getStatus() { return status; }
    public void setStatus(DueDateStatus status) { this.status = status; }

    public String getActivePairKey() { return activePairKey; }
    public void setActivePairKey(String activePairKey) { this.activePairKey = activePairKey; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public LocalDateTime getSettledAt() { return settledAt; }
    public void setSettledAt(LocalDateTime settledAt) { this.settledAt = settledAt; }
}
