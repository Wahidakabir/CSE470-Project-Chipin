package com.chipin.chipin.controller;

import com.chipin.chipin.dto.AssignDebtDueDateRequest;
import com.chipin.chipin.dto.DebtDueDateResponseDTO;
import com.chipin.chipin.dto.DebtReminderDTO;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.model.DebtDueDate;
import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.DebtReminderService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * REST API controller for Feature 14: Smart Debt Reminder and Overdue Management.
 * Uses authenticated session identity and dynamic active workspace resolution in production.
 */
@RestController
@RequestMapping("/api/reminders")
public class DebtReminderApiController {

    private static final String DEFAULT_GROUP_ID = "group_01";

    private final DebtReminderService reminderService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public DebtReminderApiController(DebtReminderService reminderService,
                                     BillWorkspaceService workspaces,
                                     CurrentUserAdvice userAdvice) {
        this.reminderService = reminderService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public DebtReminderApiController(DebtReminderService reminderService) {
        this(reminderService, null, null);
    }

    private String requireUser(HttpSession session, String suppliedUser) {
        if (userAdvice == null) {
            return suppliedUser;
        }
        String resolved = session != null ? userAdvice.resolveCurrentUser(session) : null;
        if (resolved == null || resolved.isBlank() || "Guest".equalsIgnoreCase(resolved)) {
            throw new SecurityException("Access denied: authenticated user session is required.");
        }
        if (suppliedUser != null && !suppliedUser.isBlank() && !resolved.equalsIgnoreCase(suppliedUser.trim())) {
            throw new SecurityException("Access denied: cannot act as another user.");
        }
        return resolved.trim();
    }

    private String resolveGroupId(HttpSession session, String effectiveUser, String requestedGroupId) {
        if (workspaces == null || userAdvice == null) {
            return (requestedGroupId != null && !requestedGroupId.isBlank()) ? requestedGroupId.trim() : DEFAULT_GROUP_ID;
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), effectiveUser);
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(effectiveUser)) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        if (requestedGroupId != null && !requestedGroupId.isBlank()
                && !requestedGroupId.trim().equalsIgnoreCase(ws.groupId())) {
            throw new SecurityException("Access denied: requested group does not match your active workspace.");
        }
        return ws.groupId();
    }

    @GetMapping("/dashboard")
    public ResponseEntity<OverdueDashboardDTO> getOverdueDashboard(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
            HttpSession session) {
        String user = requireUser(session, currentUser);
        String gid = resolveGroupId(session, user, groupId);
        return ResponseEntity.ok(reminderService.getOverdueDashboard(gid, user, asOfDate));
    }

    @PutMapping("/due-dates")
    public ResponseEntity<DebtDueDateResponseDTO> assignDueDate(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @Valid @RequestBody AssignDebtDueDateRequest request,
            HttpSession session) {
        String user = requireUser(session, currentUser);
        String gid = resolveGroupId(session, user, groupId);
        DebtDueDate saved = reminderService.assignDueDate(
                gid,
                user,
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
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
            HttpSession session) {
        String user = requireUser(session, currentUser);
        String gid = resolveGroupId(session, user, groupId);
        reminderService.authorizeGroupMember(gid, user);
        List<DebtReminder> emitted = reminderService.processReminders(gid, asOfDate);
        List<DebtReminderDTO> dtos = emitted.stream()
                .map(r -> DebtReminderDTO.fromEntity(r, user))
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/history")
    public ResponseEntity<List<DebtReminderDTO>> getHistory(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @RequestParam(required = false) String recipientFilter,
            HttpSession session) {
        String user = requireUser(session, currentUser);
        String gid = resolveGroupId(session, user, groupId);
        return ResponseEntity.ok(reminderService.getAuthorizedReminderHistory(gid, user, recipientFilter));
    }

    @PostMapping("/{reminderId}/acknowledge")
    public ResponseEntity<DebtReminderDTO> acknowledgeReminder(
            @PathVariable Long reminderId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            HttpSession session) {
        String user = requireUser(session, currentUser);
        String gid = resolveGroupId(session, user, groupId);
        DebtReminder updated = reminderService.acknowledgeReminder(gid, reminderId, user);
        return ResponseEntity.ok(DebtReminderDTO.fromEntity(updated, user));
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
