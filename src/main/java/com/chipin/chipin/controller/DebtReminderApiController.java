package com.chipin.chipin.controller;

import com.chipin.chipin.dto.AssignDebtDueDateRequest;
import com.chipin.chipin.dto.DebtDueDateResponseDTO;
import com.chipin.chipin.dto.DebtReminderDTO;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.model.DebtDueDate;
import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.service.DebtReminderService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * REST API controller for Feature 14: Smart Debt Reminder and Overdue Management.
 */
@RestController
@RequestMapping("/api/reminders")
public class DebtReminderApiController {

    private static final String DEFAULT_GROUP_ID = "group_01";

    private final DebtReminderService reminderService;

    public DebtReminderApiController(DebtReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @GetMapping("/dashboard")
    public ResponseEntity<OverdueDashboardDTO> getOverdueDashboard(
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        return ResponseEntity.ok(reminderService.getOverdueDashboard(groupId, currentUser, asOfDate));
    }

    @PutMapping("/due-dates")
    public ResponseEntity<DebtDueDateResponseDTO> assignDueDate(
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @Valid @RequestBody AssignDebtDueDateRequest request) {
        DebtDueDate saved = reminderService.assignDueDate(
                groupId,
                currentUser,
                request.getFromUserId(),
                request.getToUserId(),
                request.getDueDate(),
                null,
                request.getNote()
        );
        return ResponseEntity.ok(DebtDueDateResponseDTO.fromEntity(saved));
    }

    @PostMapping("/run")
    public ResponseEntity<List<DebtReminderDTO>> runReminders(
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate) {
        // Authorize user membership via dashboard check before scanning reminders.
        reminderService.getOverdueDashboard(groupId, currentUser, asOfDate);
        List<DebtReminder> emitted = reminderService.processReminders(groupId, asOfDate);
        List<DebtReminderDTO> dtos = emitted.stream()
                .map(r -> DebtReminderDTO.fromEntity(r, currentUser))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/history")
    public ResponseEntity<List<DebtReminderDTO>> getHistory(
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @RequestParam(required = false) String recipientFilter) {
        return ResponseEntity.ok(reminderService.getAuthorizedReminderHistory(groupId, currentUser, recipientFilter));
    }

    @PostMapping("/{reminderId}/acknowledge")
    public ResponseEntity<DebtReminderDTO> acknowledgeReminder(
            @PathVariable Long reminderId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser) {
        DebtReminder updated = reminderService.acknowledgeReminder(groupId, reminderId, currentUser);
        return ResponseEntity.ok(DebtReminderDTO.fromEntity(updated, currentUser));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleSecurity(SecurityException ex) {
        return ResponseEntity.status(403).body(Map.of(
                "status", 403,
                "error", "Forbidden",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(409).body(Map.of(
                "status", 409,
                "error", "Conflict",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(400).body(Map.of(
                "status", 400,
                "error", "Bad Request",
                "message", ex.getMessage()
        ));
    }
}
