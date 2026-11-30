package com.chipin.chipin.controller;

import com.chipin.chipin.dto.PaymentVerificationResponseDTO;
import com.chipin.chipin.dto.SubmitVerificationRequest;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.PaymentVerificationService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

@Controller
@RequestMapping("/verifications")
public class PaymentVerificationController {

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final PaymentVerificationService verificationService;
    private final DebtSimplificationService debtService;
    private final VerificationAuthorizationService authService;

    public PaymentVerificationController(PaymentVerificationService verificationService,
                                         DebtSimplificationService debtService,
                                         VerificationAuthorizationService authService) {
        this.verificationService = verificationService;
        this.debtService = debtService;
        this.authService = authService;
    }

    @GetMapping
    public String viewVerificationsPage(@RequestParam(defaultValue = "Mufliha") String currentUser,
                                        @RequestParam(required = false) String prefillFrom,
                                        @RequestParam(required = false) String prefillTo,
                                        @RequestParam(required = false) BigDecimal prefillAmount,
                                        Model model) {
        boolean isAdmin = authService.isAdmin(currentUser);

        List<PaymentVerificationResponseDTO> pendingForMe = verificationService
                .getPendingVerificationsForReceiver(DEFAULT_GROUP_ID, currentUser).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, currentUser, isAdmin))
                .toList();

        List<PaymentVerificationResponseDTO> myClaims = verificationService
                .getClaimsByDebtor(DEFAULT_GROUP_ID, currentUser).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, currentUser, isAdmin))
                .toList();

        List<PaymentVerificationResponseDTO> disputedClaims = verificationService
                .getDisputedVerifications(DEFAULT_GROUP_ID).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, currentUser, isAdmin))
                .toList();

        List<PaymentVerificationResponseDTO> allHistory = verificationService
                .getAllVerificationsForGroup(DEFAULT_GROUP_ID).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, currentUser, isAdmin))
                .toList();

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        model.addAttribute("isAdmin", isAdmin);
        model.addAttribute("pendingForMe", pendingForMe);
        model.addAttribute("myClaims", myClaims);
        model.addAttribute("disputedClaims", disputedClaims);
        model.addAttribute("allHistory", allHistory);
        model.addAttribute("simplifiedDebts", debtService.getOverview(DEFAULT_GROUP_ID, DEMO_MEMBERS).getSimplifiedPayments());

        // Prefill values from Debts page "Verify payment" action button
        model.addAttribute("prefillFrom", prefillFrom != null ? prefillFrom : currentUser);
        model.addAttribute("prefillTo", prefillTo);
        model.addAttribute("prefillAmount", prefillAmount);

        if (!model.containsAttribute("submitForm")) {
            SubmitVerificationRequest form = new SubmitVerificationRequest();
            form.setFromUserId(prefillFrom != null ? prefillFrom : currentUser);
            form.setToUserId(prefillTo);
            form.setAmount(prefillAmount);
            model.addAttribute("submitForm", form);
        }

        return "verifications";
    }

    @PostMapping("/submit")
    public String submitClaim(@RequestParam("file") MultipartFile file,
                              @RequestParam String currentUser,
                              @Valid @ModelAttribute("submitForm") SubmitVerificationRequest form,
                              BindingResult bindingResult,
                              RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.submitForm", bindingResult);
            redirectAttributes.addFlashAttribute("submitForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/verifications?currentUser=" + currentUser;
        }

        try {
            verificationService.createVerificationRequest(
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
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment claim submitted successfully! Awaiting verification from " + form.getToUserId() + ".");
        } catch (ActiveClaimConflictException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", "Failed to submit payment verification: " + e.getMessage());
        }

        return "redirect:/verifications?currentUser=" + currentUser;
    }

    @PostMapping("/{id}/confirm")
    public String confirmPayment(@PathVariable Long id,
                                 @RequestParam String currentUser,
                                 RedirectAttributes redirectAttributes) {
        try {
            PaymentVerification confirmed = verificationService.confirmPayment(id, currentUser);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment confirmed! Ledger updated: " + confirmed.getFromUserId() + " paid "
                            + confirmed.getToUserId() + " ৳" + confirmed.getAmount() + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications?currentUser=" + currentUser;
    }

    @PostMapping("/{id}/reject")
    public String rejectPayment(@PathVariable Long id,
                                @RequestParam String currentUser,
                                @RequestParam String rejectionReason,
                                RedirectAttributes redirectAttributes) {
        try {
            verificationService.rejectPayment(id, currentUser, rejectionReason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment claim rejected. Ledger remains unresolved.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications?currentUser=" + currentUser;
    }

    @PostMapping("/{id}/dispute")
    public String disputeRejection(@PathVariable Long id,
                                   @RequestParam String currentUser,
                                   @RequestParam String disputeReason,
                                   RedirectAttributes redirectAttributes) {
        try {
            verificationService.disputeRejection(id, currentUser, disputeReason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Rejection disputed. The claim has been forwarded to group administrators for review.");
        } catch (ActiveClaimConflictException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications?currentUser=" + currentUser;
    }

    @PostMapping("/{id}/admin-resolve")
    public String adminResolve(@PathVariable Long id,
                               @RequestParam String currentUser,
                               @RequestParam String decision,
                               @RequestParam String adminNote,
                               RedirectAttributes redirectAttributes) {
        try {
            PaymentVerification resolved = verificationService.adminResolve(id, currentUser, decision, adminNote);
            String action = resolved.getStatus().name().contains("CONFIRMED") ? "approved and settled" : "upheld as rejected";
            redirectAttributes.addFlashAttribute("successMessage",
                    "Administrator decision recorded: Dispute " + action + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications?currentUser=" + currentUser;
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<Resource> streamEvidence(@PathVariable Long id,
                                                   @RequestParam String currentUser) {
        try {
            PaymentVerification pv = verificationService.getVerificationById(id);
            Resource resource = verificationService.loadEvidenceResource(id, currentUser);

            String mediaType = "IMAGE".equalsIgnoreCase(pv.getFileType())
                    ? (pv.getStoredFileName().endsWith(".png") ? MediaType.IMAGE_PNG_VALUE : MediaType.IMAGE_JPEG_VALUE)
                    : MediaType.APPLICATION_PDF_VALUE;

            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + pv.getOriginalFileName() + "\"")
                    .header("X-Content-Type-Options", "nosniff")
                    .header(HttpHeaders.CACHE_CONTROL, "private, no-cache, no-store, must-revalidate")
                    .contentType(MediaType.parseMediaType(mediaType))
                    .body(resource);
        } catch (SecurityException e) {
            return ResponseEntity.status(403).build();
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }
}
