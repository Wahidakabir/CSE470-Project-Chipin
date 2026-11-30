package com.chipin.chipin.controller;

import com.chipin.chipin.dto.*;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.PaymentVerificationService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import jakarta.validation.Valid;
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

    public PaymentVerificationApiController(PaymentVerificationService verificationService,
                                            VerificationAuthorizationService authService) {
        this.verificationService = verificationService;
        this.authService = authService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaymentVerificationResponseDTO> submitClaim(
            @RequestParam("file") MultipartFile file,
            @Valid @ModelAttribute SubmitVerificationRequest form) throws IOException {
        PaymentVerification pv = verificationService.createVerificationRequest(
                DEFAULT_GROUP_ID,
                form.getFromUserId(),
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
            @RequestParam(required = false, defaultValue = "Mufliha") String currentUser) {
        PaymentVerification pv = verificationService.getVerificationById(id);
        boolean isAdmin = authService.isAdmin(currentUser);
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv, currentUser, isAdmin));
    }

    @GetMapping("/pending")
    public ResponseEntity<List<PaymentVerificationResponseDTO>> getPendingForReceiver(
            @RequestParam String receiverId) {
        List<PaymentVerificationResponseDTO> list = verificationService
                .getPendingVerificationsForReceiver(DEFAULT_GROUP_ID, receiverId).stream()
                .map(PaymentVerificationResponseDTO::fromEntity)
                .toList();
        return ResponseEntity.ok(list);
    }

    @PostMapping("/{id}/confirm")
    public ResponseEntity<PaymentVerificationResponseDTO> confirmPayment(
            @PathVariable Long id,
            @RequestBody Map<String, String> payload) {
        String reviewerId = payload.get("reviewerId");
        if (reviewerId == null || reviewerId.isBlank()) {
            throw new IllegalArgumentException("reviewerId is required.");
        }
        PaymentVerification pv = verificationService.confirmPayment(id, reviewerId);
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping("/{id}/reject")
    public ResponseEntity<PaymentVerificationResponseDTO> rejectPayment(
            @PathVariable Long id,
            @Valid @RequestBody RejectVerificationRequest request) {
        PaymentVerification pv = verificationService.rejectPayment(id, request.getReviewerId(), request.getRejectionReason());
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping("/{id}/dispute")
    public ResponseEntity<PaymentVerificationResponseDTO> disputeRejection(
            @PathVariable Long id,
            @Valid @RequestBody DisputeVerificationRequest request) {
        PaymentVerification pv = verificationService.disputeRejection(id, request.getDebtorId(), request.getDisputeReason());
        return ResponseEntity.ok(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping("/{id}/admin-resolve")
    public ResponseEntity<PaymentVerificationResponseDTO> adminResolve(
            @PathVariable Long id,
            @Valid @RequestBody AdminReviewRequest request) {
        PaymentVerification pv = verificationService.adminResolve(
                id, request.getAdminId(), request.getDecision(), request.getAdminNote());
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
