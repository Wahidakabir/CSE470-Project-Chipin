package com.chipin.chipin.controller;

import com.chipin.chipin.dto.*;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.GroupService;
import com.chipin.chipin.service.PaymentVerificationService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/verifications")
public class PaymentVerificationApiController {

    private static final String DEFAULT_GROUP_ID = "group_01";

    private final PaymentVerificationService verificationService;
    private final VerificationAuthorizationService authService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;
    private final GroupService groupService;

    @Autowired
    public PaymentVerificationApiController(PaymentVerificationService verificationService,
                                            VerificationAuthorizationService authService,
                                            BillWorkspaceService workspaces,
                                            CurrentUserAdvice userAdvice,
                                            @Autowired(required = false) GroupService groupService) {
        this.verificationService = verificationService;
        this.authService = authService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
        this.groupService = groupService;
    }

    public PaymentVerificationApiController(PaymentVerificationService verificationService,
                                            VerificationAuthorizationService authService,
                                            BillWorkspaceService workspaces,
                                            CurrentUserAdvice userAdvice) {
        this(verificationService, authService, workspaces, userAdvice, null);
    }

    public PaymentVerificationApiController(PaymentVerificationService verificationService,
                                            VerificationAuthorizationService authService) {
        this(verificationService, authService, null, null, null);
    }

    private boolean isWorkspaceAdmin(BillWorkspace ws, String effectiveUser) {
        if (ws != null && ws.groupId().startsWith("grp_") && groupService != null) {
            return groupService.findByWorkspaceKey(ws.groupId())
                    .map(group -> {
                        String ownerUsername = group.getOwnerUsername();
                        if (ownerUsername == null) {
                            return false;
                        }
                        if (effectiveUser.equalsIgnoreCase(ownerUsername)) {
                            return true;
                        }
                        return groupService.getMembers(group.getId()).stream()
                                .anyMatch(m -> ownerUsername.equalsIgnoreCase(m.getMemberUsername())
                                        && effectiveUser.equalsIgnoreCase(m.getMemberDisplayName()));
                    })
                    .orElse(false);
        }
        return authService.isAdmin(effectiveUser);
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

    private BillWorkspace resolveWorkspace(HttpSession session, String effectiveUser) {
        if (workspaces == null || userAdvice == null) {
            return new BillWorkspace(DEFAULT_GROUP_ID, List.of("Afifa", "Mufliha", "Musarrat", "Sayma"));
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), effectiveUser);
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(effectiveUser)) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        return ws;
    }

    private PaymentVerification requireVerificationInWorkspace(Long id, BillWorkspace ws) {
        PaymentVerification pv = verificationService.getVerificationById(id);
        if (workspaces != null && !ws.groupId().equalsIgnoreCase(pv.getGroupId())) {
            throw new SecurityException("Access denied: payment claim #" + id + " belongs to another group.");
        }
        return pv;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaymentVerificationResponseDTO> submitClaim(
            @RequestParam("file") MultipartFile file,
            @Valid @ModelAttribute SubmitVerificationRequest form,
            HttpSession session) throws IOException {
        String user = requireSessionUser(session, form.getFromUserId());
        BillWorkspace ws = resolveWorkspace(session, user);
        if (workspaces != null && !ws.hasMember(form.getToUserId())) {
            throw new IllegalArgumentException("Payee must be a member of the active group.");
        }
        PaymentVerification pv = verificationService.createVerificationRequest(
                ws.groupId(),
                userAdvice != null ? user : form.getFromUserId(),
                form.getToUserId(),
                form.getAmount(),
                form.getPaymentDate(),
                form.getPaymentMethod(),
                form.getTransactionReference(),
                form.getNotes(),
                file
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PaymentVerificationResponseDTO> getVerification(
            @PathVariable Long id,
            @RequestParam(required = false) String currentUser,
            HttpSession session) {
        String user = userAdvice != null
                ? requireSessionUser(session, currentUser)
                : (currentUser != null && !currentUser.isBlank() ? currentUser : "Mufliha");
        BillWorkspace ws = resolveWorkspace(session, user);
        PaymentVerification pv = requireVerificationInWorkspace(id, ws);
        boolean isAdmin = isWorkspaceAdmin(ws, user);
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv, user, isAdmin));
    }

    @GetMapping("/pending")
    public ResponseEntity<List<PaymentVerificationResponseDTO>> getPendingForReceiver(
            @RequestParam(required = false) String receiverId,
            HttpSession session) {
        String user = requireSessionUser(session, receiverId);
        BillWorkspace ws = resolveWorkspace(session, user);
        List<PaymentVerificationResponseDTO> list = verificationService
                .getPendingVerificationsForReceiver(ws.groupId(), user).stream()
                .map(PaymentVerificationResponseDTO::fromEntity)
                .toList();
        return ResponseEntity.ok(list);
    }

    @PostMapping("/{id}/confirm")
    public ResponseEntity<PaymentVerificationResponseDTO> confirmPayment(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload,
            HttpSession session) {
        String reviewerId = payload.get("reviewerId");
        if (userAdvice == null && (reviewerId == null || reviewerId.isBlank())) {
            throw new IllegalArgumentException("reviewerId is required.");
        }
        String user = requireSessionUser(session, reviewerId);
        BillWorkspace ws = resolveWorkspace(session, user);
        requireVerificationInWorkspace(id, ws);
        PaymentVerification pv = verificationService.confirmPayment(id, user);
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<PaymentVerificationResponseDTO> rejectPayment(
            @PathVariable Long id,
            @Valid @RequestBody RejectVerificationRequest request,
            HttpSession session) {
        String user = requireSessionUser(session, request.getReviewerId());
        BillWorkspace ws = resolveWorkspace(session, user);
        requireVerificationInWorkspace(id, ws);
        PaymentVerification pv = verificationService.rejectPayment(id, user, request.getRejectionReason());
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping("/{id}/dispute")
    public ResponseEntity<PaymentVerificationResponseDTO> disputeRejection(
            @PathVariable Long id,
            @Valid @RequestBody DisputeVerificationRequest request,
            HttpSession session) {
        String user = requireSessionUser(session, request.getDebtorId());
        BillWorkspace ws = resolveWorkspace(session, user);
        requireVerificationInWorkspace(id, ws);
        PaymentVerification pv = verificationService.disputeRejection(id, user, request.getDisputeReason());
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping("/{id}/admin-resolve")
    public ResponseEntity<PaymentVerificationResponseDTO> adminResolve(
            @PathVariable Long id,
            @Valid @RequestBody AdminReviewRequest request,
            HttpSession session) {
        String user = requireSessionUser(session, request.getAdminId());
        BillWorkspace ws = resolveWorkspace(session, user);
        requireVerificationInWorkspace(id, ws);
        PaymentVerification pv = verificationService.adminResolve(
                id, user, request.getDecision(), request.getAdminNote());
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    // --- Error Handlers mapping to HTTP status codes ---

    @ExceptionHandler(ActiveClaimConflictException.class)
    public ResponseEntity<Map<String, Object>> handleActiveClaimConflict(ActiveClaimConflictException ex) {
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

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, Object>> handleBadRequest(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "status", 400,
                "error", "Bad Request",
                "message", ex.getMessage()
        ));
    }
}
