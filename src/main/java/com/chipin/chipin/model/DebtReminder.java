package com.chipin.chipin.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Persistent in-app reminder event and audit history entry (Feature 14).
 * Protected against duplicates by a database unique constraint on idempotency_key.
 * Never deleted when the associated debt is later settled.
 */
@Entity
@Table(
    name = "debt_reminders",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_debt_reminder_idempotency",
            columnNames = {"idempotency_key"}
        )
    },
    indexes = {
        @Index(name = "idx_debt_reminder_group_created", columnList = "groupId, createdAt"),
        @Index(name = "idx_debt_reminder_recipient", columnList = "groupId, debtorUserId, createdAt"),
        @Index(name = "idx_debt_reminder_target", columnList = "targetType, targetId")
    },
    check = {
        @CheckConstraint(name = "chk_debt_reminder_remaining_positive", constraint = "remaining_amount_snapshot > 0"),
        @CheckConstraint(name = "chk_debt_reminder_days_non_neg", constraint = "days_overdue_at_send >= 0")
    }
)
public class DebtReminder {

    public static final String IDEMPOTENCY_CONSTRAINT = "uk_debt_reminder_idempotency";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String groupId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ReminderTargetType targetType;

    @Column(nullable = false)
    private Long targetId;

    @Column(nullable = false)
    private String debtorUserId;   // Recipient

    @Column(nullable = false)
    private String creditorUserId; // Payee

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private DebtReminderType reminderType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReminderDeliveryStatus deliveryStatus;

    @Column(name = "idempotency_key", nullable = false, length = 200)
    private String idempotencyKey;

    @Column(nullable = false)
    private LocalDate dueDateSnapshot;

    @Column(name = "days_overdue_at_send", nullable = false)
    private long daysOverdueAtSend;

    @Column(name = "original_amount_snapshot", precision = 12, scale = 2, nullable = false)
    private BigDecimal originalAmountSnapshot;

    @Column(name = "remaining_amount_snapshot", precision = 12, scale = 2, nullable = false)
    private BigDecimal remainingAmountSnapshot;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "reminder_date")
    private LocalDate reminderDate;

    private LocalDateTime acknowledgedAt;

    public DebtReminder() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Long getVersion() { return version; }
    public void setVersion(Long version) { this.version = version; }

    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }

    public ReminderTargetType getTargetType() { return targetType; }
    public void setTargetType(ReminderTargetType targetType) { this.targetType = targetType; }

    public Long getTargetId() { return targetId; }
    public void setTargetId(Long targetId) { this.targetId = targetId; }

    public String getDebtorUserId() { return debtorUserId; }
    public void setDebtorUserId(String debtorUserId) { this.debtorUserId = debtorUserId; }

    public String getCreditorUserId() { return creditorUserId; }
    public void setCreditorUserId(String creditorUserId) { this.creditorUserId = creditorUserId; }

    public DebtReminderType getReminderType() { return reminderType; }
    public void setReminderType(DebtReminderType reminderType) { this.reminderType = reminderType; }

    public ReminderDeliveryStatus getDeliveryStatus() { return deliveryStatus; }
    public void setDeliveryStatus(ReminderDeliveryStatus deliveryStatus) {
        this.deliveryStatus = deliveryStatus;
    }

    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }

    public LocalDate getDueDateSnapshot() { return dueDateSnapshot; }
    public void setDueDateSnapshot(LocalDate dueDateSnapshot) { this.dueDateSnapshot = dueDateSnapshot; }

    public long getDaysOverdueAtSend() { return daysOverdueAtSend; }
    public void setDaysOverdueAtSend(long daysOverdueAtSend) { this.daysOverdueAtSend = daysOverdueAtSend; }

    public BigDecimal getOriginalAmountSnapshot() { return originalAmountSnapshot; }
    public void setOriginalAmountSnapshot(BigDecimal originalAmountSnapshot) {
        this.originalAmountSnapshot = originalAmountSnapshot;
    }

    public BigDecimal getRemainingAmountSnapshot() { return remainingAmountSnapshot; }
    public void setRemainingAmountSnapshot(BigDecimal remainingAmountSnapshot) {
        this.remainingAmountSnapshot = remainingAmountSnapshot;
    }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDate getReminderDate() { return reminderDate; }
    public void setReminderDate(LocalDate reminderDate) { this.reminderDate = reminderDate; }

    public LocalDateTime getAcknowledgedAt() { return acknowledgedAt; }
    public void setAcknowledgedAt(LocalDateTime acknowledgedAt) { this.acknowledgedAt = acknowledgedAt; }
}
