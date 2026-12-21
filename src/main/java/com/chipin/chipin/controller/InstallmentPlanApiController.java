package com.chipin.chipin.controller;

import com.chipin.chipin.dto.*;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.InstallmentPlanService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * REST API controller for Feature 13: Installment-Based Debt Repayment System.
 * Enforces session-based user identity and active workspace authorization.
 */
@RestController
@RequestMapping("/api/installments")
public class InstallmentPlanApiController {

    private static final String DEFAULT_GROUP_ID = "group_01";

    private final InstallmentPlanService installmentPlanService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public InstallmentPlanApiController(InstallmentPlanService installmentPlanService,
                                        BillWorkspaceService workspaces,
                                        CurrentUserAdvice userAdvice) {
        this.installmentPlanService = installmentPlanService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public InstallmentPlanApiController(InstallmentPlanService installmentPlanService) {
        this(installmentPlanService, null, null);
    }

    private String requireSessionUser(HttpSession session, String suppliedUser) {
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

    private String resolveAuthorizedGroupId(HttpSession session, String effectiveUser, String requestedGroupId) {
        if (workspaces == null || userAdvice == null) {
            return requestedGroupId != null && !requestedGroupId.isBlank() ? requestedGroupId.trim() : DEFAULT_GROUP_ID;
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

    @GetMapping
    public ResponseEntity<List<InstallmentPlanResponseDTO>> listPlans(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            HttpSession session) {
        String user = requireSessionUser(session, currentUser);
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        return ResponseEntity.ok(installmentPlanService.getPlanDtosForGroup(gid, user));
    }

    @GetMapping("/{planId}")
    public ResponseEntity<InstallmentPlanResponseDTO> getPlan(
            @PathVariable Long planId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            HttpSession session) {
        String user = requireSessionUser(session, currentUser);
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        InstallmentPlan plan = installmentPlanService.getPlanForGroup(gid, planId, user);
        return ResponseEntity.ok(installmentPlanService.toPlanDto(plan, user));
    }

    @PostMapping
    public ResponseEntity<InstallmentPlanResponseDTO> requestPlan(
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @Valid @RequestBody RequestInstallmentPlanRequest request,
            HttpSession session) {
        String user = requireSessionUser(session, currentUser);
        if (userAdvice != null && request.getFromUserId() != null && !request.getFromUserId().isBlank()
                && !user.equalsIgnoreCase(request.getFromUserId().trim())) {
            throw new SecurityException("Access denied: you cannot request an installment plan on behalf of another user.");
        }
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        String fromUser = userAdvice != null ? user : request.getFromUserId();
        InstallmentPlan plan = installmentPlanService.requestPlan(
                gid,
                user,
                fromUser,
                request.getToUserId(),
                request.getProposedInstallmentAmount(),
                request.getFrequency(),
                request.getFirstDueDate(),
                request.getNote()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(installmentPlanService.toPlanDto(plan, user));
    }

    @PostMapping("/{planId}/approve")
    public ResponseEntity<InstallmentPlanResponseDTO> approvePlan(
            @PathVariable Long planId,
            @RequestParam(required = false) String groupId,
            @Valid @RequestBody PlanDecisionRequest request,
            HttpSession session) {
        String user = requireSessionUser(session, request.getReviewerId());
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        InstallmentPlan approved = installmentPlanService.approvePlan(
                gid, planId, user, request.getDecisionNote());
        return ResponseEntity.ok(installmentPlanService.toPlanDto(approved, user));
    }

    @PostMapping("/{planId}/reject")
    public ResponseEntity<InstallmentPlanResponseDTO> rejectPlan(
            @PathVariable Long planId,
            @RequestParam(required = false) String groupId,
            @Valid @RequestBody PlanDecisionRequest request,
            HttpSession session) {
        String user = requireSessionUser(session, request.getReviewerId());
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        InstallmentPlan rejected = installmentPlanService.rejectPlan(
                gid, planId, user, request.getDecisionNote());
        return ResponseEntity.ok(installmentPlanService.toPlanDto(rejected, user));
    }

    @PostMapping("/{planId}/cancel")
    public ResponseEntity<InstallmentPlanResponseDTO> cancelPlan(
            @PathVariable Long planId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @RequestParam(required = false) String reason,
            HttpSession session) {
        String user = requireSessionUser(session, currentUser);
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        InstallmentPlan cancelled = installmentPlanService.cancelPlan(gid, planId, user, reason);
        return ResponseEntity.ok(installmentPlanService.toPlanDto(cancelled, user));
    }

    @PostMapping(value = "/{planId}/items/{itemId}/pay", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaymentVerificationResponseDTO> payInstallment(
            @PathVariable Long planId,
            @PathVariable Long itemId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
            @RequestParam String paymentMethod,
            @RequestParam(required = false) String transactionReference,
            @RequestParam(required = false) String notes,
            @RequestParam("file") MultipartFile file,
            HttpSession session) throws IOException {
        String user = requireSessionUser(session, currentUser);
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                gid, planId, itemId, user, amount, paymentDate, paymentMethod, transactionReference, notes, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping(value = "/{planId}/pay-remaining", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaymentVerificationResponseDTO> payRemainingBalance(
            @PathVariable Long planId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String currentUser,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
            @RequestParam String paymentMethod,
            @RequestParam(required = false) String transactionReference,
            @RequestParam(required = false) String notes,
            @RequestParam("file") MultipartFile file,
            HttpSession session) throws IOException {
        String user = requireSessionUser(session, currentUser);
        String gid = resolveAuthorizedGroupId(session, user, groupId);
        PaymentVerification pv = installmentPlanService.submitRemainingBalancePayment(
                gid, planId, user, amount, paymentDate, paymentMethod, transactionReference, notes, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @ExceptionHandler(ActiveClaimConflictException.class)
    public ResponseEntity<Map<String, Object>> handleActiveConflict(ActiveClaimConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                "status", 409,
                "error", "Conflict",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleSecurity(SecurityException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                "status", 403,
                "error", "Forbidden",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleConflictState(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                "status", 409,
                "error", "Conflict",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "status", 400,
                "error", "Bad Request",
                "message", ex.getMessage()
        ));
    }
}
