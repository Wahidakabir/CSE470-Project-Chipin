package com.chipin.chipin.dto;

import com.chipin.chipin.model.DebtDueDate;
import com.chipin.chipin.model.DueDateStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public class DebtDueDateResponseDTO {

    private Long id;
    private String groupId;
    private String fromUserId;
    private String toUserId;
    private LocalDate dueDate;
    private BigDecimal originalDebtSnapshot;
    private DueDateStatus status;
    private String assignedByUserId;
    private String note;

    public DebtDueDateResponseDTO() {}

    public static DebtDueDateResponseDTO fromEntity(DebtDueDate entity) {
        DebtDueDateResponseDTO dto = new DebtDueDateResponseDTO();
        dto.id = entity.getId();
        dto.groupId = entity.getGroupId();
        dto.fromUserId = entity.getFromUserId();
        dto.toUserId = entity.getToUserId();
        dto.dueDate = entity.getDueDate();
        dto.originalDebtSnapshot = entity.getOriginalDebtSnapshot();
        dto.status = entity.getStatus();
        dto.assignedByUserId = entity.getAssignedByUserId();
        dto.note = entity.getNote();
        return dto;
    }

    public Long getId() { return id; }
    public String getGroupId() { return groupId; }
    public String getFromUserId() { return fromUserId; }
    public String getToUserId() { return toUserId; }
    public LocalDate getDueDate() { return dueDate; }
    public BigDecimal getOriginalDebtSnapshot() { return originalDebtSnapshot; }
    public DueDateStatus getStatus() { return status; }
    public String getAssignedByUserId() { return assignedByUserId; }
    public String getNote() { return note; }
}
