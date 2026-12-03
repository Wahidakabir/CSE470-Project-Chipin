package com.chipin.chipin.controller;

import com.chipin.chipin.dto.*;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.InstallmentPlanService;
import jakarta.validation.Valid;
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
 */
@RestController
@RequestMapping("/api/installments")
public class InstallmentPlanApiController {

    private static final String DEFAULT_GROUP_ID = "group_01";

    private final InstallmentPlanService installmentPlanService;

    public InstallmentPlanApiController(InstallmentPlanService installmentPlanService) {
        this.installmentPlanService = installmentPlanService;
    }

    @GetMapping
    public ResponseEntity<List<InstallmentPlanResponseDTO>> listPlans(
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser) {
        return ResponseEntity.ok(installmentPlanService.getPlanDtosForGroup(groupId, currentUser));
    }

    @GetMapping("/{planId}")
    public ResponseEntity<InstallmentPlanResponseDTO> getPlan(
            @PathVariable Long planId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser) {
        InstallmentPlan plan = installmentPlanService.getPlanForGroup(groupId, planId, currentUser);
        return ResponseEntity.ok(installmentPlanService.toPlanDto(plan, currentUser));
    }

    @PostMapping
    public ResponseEntity<InstallmentPlanResponseDTO> requestPlan(
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @Valid @RequestBody RequestInstallmentPlanRequest request) {
        InstallmentPlan plan = installmentPlanService.requestPlan(
                groupId,
                currentUser,
                request.getFromUserId(),
                request.getToUserId(),
                request.getProposedInstallmentAmount(),
                request.getFrequency(),
                request.getFirstDueDate(),
                request.getNote()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(installmentPlanService.toPlanDto(plan, currentUser));
    }

    @PostMapping("/{planId}/approve")
    public ResponseEntity<InstallmentPlanResponseDTO> approvePlan(
            @PathVariable Long planId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @Valid @RequestBody PlanDecisionRequest request) {
        InstallmentPlan approved = installmentPlanService.approvePlan(
                groupId, planId, request.getReviewerId(), request.getDecisionNote());
        return ResponseEntity.ok(installmentPlanService.toPlanDto(approved, request.getReviewerId()));
    }

    @PostMapping("/{planId}/reject")
    public ResponseEntity<InstallmentPlanResponseDTO> rejectPlan(
            @PathVariable Long planId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @Valid @RequestBody PlanDecisionRequest request) {
        InstallmentPlan rejected = installmentPlanService.rejectPlan(
                groupId, planId, request.getReviewerId(), request.getDecisionNote());
        return ResponseEntity.ok(installmentPlanService.toPlanDto(rejected, request.getReviewerId()));
    }

    @PostMapping("/{planId}/cancel")
    public ResponseEntity<InstallmentPlanResponseDTO> cancelPlan(
            @PathVariable Long planId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @RequestParam(required = false) String reason) {
        InstallmentPlan cancelled = installmentPlanService.cancelPlan(groupId, planId, currentUser, reason);
        return ResponseEntity.ok(installmentPlanService.toPlanDto(cancelled, currentUser));
    }

    @PostMapping(value = "/{planId}/items/{itemId}/pay", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaymentVerificationResponseDTO> payInstallment(
            @PathVariable Long planId,
            @PathVariable Long itemId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
            @RequestParam String paymentMethod,
            @RequestParam(required = false) String transactionReference,
            @RequestParam(required = false) String notes,
            @RequestParam("file") MultipartFile file) throws IOException {
        PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                groupId, planId, itemId, currentUser, amount, paymentDate, paymentMethod, transactionReference, notes, file);
        return ResponseEntity.status(HttpStatus.CREATED).body(PaymentVerificationResponseDTO.fromEntity(pv));
    }

    @PostMapping(value = "/{planId}/pay-remaining", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PaymentVerificationResponseDTO> payRemainingBalance(
            @PathVariable Long planId,
            @RequestParam(defaultValue = DEFAULT_GROUP_ID) String groupId,
            @RequestParam String currentUser,
            @RequestParam(required = false) BigDecimal amount,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
            @RequestParam String paymentMethod,
            @RequestParam(required = false) String transactionReference,
            @RequestParam(required = false) String notes,
            @RequestParam("file") MultipartFile file) throws IOException {
        PaymentVerification pv = installmentPlanService.submitRemainingBalancePayment(
                groupId, planId, currentUser, amount, paymentDate, paymentMethod, transactionReference, notes, file);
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
