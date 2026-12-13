package com.chipin.chipin.dto;

import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.model.DebtReminderType;
import com.chipin.chipin.model.ReminderDeliveryStatus;
import com.chipin.chipin.model.ReminderTargetType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class DebtReminderDTO {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm");

    private Long id;
    private String groupId;
    private ReminderTargetType targetType;
    private Long targetId;
    private String debtorUserId;
    private String creditorUserId;
    private DebtReminderType reminderType;
    private String reminderTypeLabel;
    private ReminderDeliveryStatus deliveryStatus;
    private String deliveryStatusName;
    private String statusBadgeClass;

    private LocalDate dueDateSnapshot;
    private String dueDateFormatted;
    private long daysOverdueAtSend;
    private BigDecimal originalAmountSnapshot;
    private String originalAmountFormatted;
    private BigDecimal remainingAmountSnapshot;
    private String remainingAmountFormatted;

    private String message;
    private LocalDateTime createdAt;
    private String createdAtFormatted;
    private LocalDateTime acknowledgedAt;
    private String acknowledgedAtFormatted;
    private boolean canAcknowledge;

    public DebtReminderDTO() {}

    public static DebtReminderDTO fromEntity(DebtReminder r, String currentUser) {
        DebtReminderDTO dto = new DebtReminderDTO();
        dto.id = r.getId();
        dto.groupId = r.getGroupId();
        dto.targetType = r.getTargetType();
        dto.targetId = r.getTargetId();
        dto.debtorUserId = r.getDebtorUserId();
        dto.creditorUserId = r.getCreditorUserId();
        dto.reminderType = r.getReminderType();
        dto.reminderTypeLabel = labelFor(r.getReminderType());
        dto.deliveryStatus = r.getDeliveryStatus();
        dto.deliveryStatusName = r.getDeliveryStatus() != null ? r.getDeliveryStatus().name() : "";
        dto.statusBadgeClass = (r.getDeliveryStatus() == ReminderDeliveryStatus.ACKNOWLEDGED)
                ? "badge-success"
                : (r.getReminderType() == DebtReminderType.PRE_DEADLINE ? "badge-warning" : "badge-danger");

        dto.dueDateSnapshot = r.getDueDateSnapshot();
        dto.dueDateFormatted = r.getDueDateSnapshot() != null ? r.getDueDateSnapshot().format(DATE_FMT) : "";
        dto.daysOverdueAtSend = r.getDaysOverdueAtSend();
        dto.originalAmountSnapshot = scale2(r.getOriginalAmountSnapshot());
        dto.originalAmountFormatted = "৳" + dto.originalAmountSnapshot.toPlainString();
        dto.remainingAmountSnapshot = scale2(r.getRemainingAmountSnapshot());
        dto.remainingAmountFormatted = "৳" + dto.remainingAmountSnapshot.toPlainString();

        dto.message = r.getMessage();
        dto.createdAt = r.getCreatedAt();
        dto.createdAtFormatted = r.getCreatedAt() != null ? r.getCreatedAt().format(TIME_FMT) : "";
        dto.acknowledgedAt = r.getAcknowledgedAt();
        dto.acknowledgedAtFormatted = r.getAcknowledgedAt() != null ? r.getAcknowledgedAt().format(TIME_FMT) : "";

        dto.canAcknowledge = currentUser != null
                && currentUser.trim().equalsIgnoreCase(r.getDebtorUserId())
                && r.getDeliveryStatus() == ReminderDeliveryStatus.SENT;
        return dto;
    }

    private static BigDecimal scale2(BigDecimal v) {
        return v != null ? v.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    }

    private static String labelFor(DebtReminderType type) {
        if (type == DebtReminderType.PRE_DEADLINE) {
            return "Upcoming Due Date";
        }
        if (type == DebtReminderType.OVERDUE_INITIAL) {
            return "Overdue Alert";
        }
        if (type == DebtReminderType.OVERDUE_FOLLOWUP) {
            return "Overdue Follow-Up";
        }
        return "";
    }

    public Long getId() { return id; }
    public String getGroupId() { return groupId; }
    public ReminderTargetType getTargetType() { return targetType; }
    public Long getTargetId() { return targetId; }
    public String getDebtorUserId() { return debtorUserId; }
    public String getCreditorUserId() { return creditorUserId; }
    public DebtReminderType getReminderType() { return reminderType; }
    public String getReminderTypeLabel() { return reminderTypeLabel; }
    public ReminderDeliveryStatus getDeliveryStatus() { return deliveryStatus; }
    public String getDeliveryStatusName() { return deliveryStatusName; }
    public String getStatusBadgeClass() { return statusBadgeClass; }
    public LocalDate getDueDateSnapshot() { return dueDateSnapshot; }
    public String getDueDateFormatted() { return dueDateFormatted; }
    public long getDaysOverdueAtSend() { return daysOverdueAtSend; }
    public BigDecimal getOriginalAmountSnapshot() { return originalAmountSnapshot; }
    public String getOriginalAmountFormatted() { return originalAmountFormatted; }
    public BigDecimal getRemainingAmountSnapshot() { return remainingAmountSnapshot; }
    public String getRemainingAmountFormatted() { return remainingAmountFormatted; }
    public String getMessage() { return message; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public String getCreatedAtFormatted() { return createdAtFormatted; }
    public LocalDateTime getAcknowledgedAt() { return acknowledgedAt; }
    public String getAcknowledgedAtFormatted() { return acknowledgedAtFormatted; }
    public boolean isCanAcknowledge() { return canAcknowledge; }
}
