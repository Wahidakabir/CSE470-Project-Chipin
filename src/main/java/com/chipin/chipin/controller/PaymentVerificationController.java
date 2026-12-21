package com.chipin.chipin.controller;

import com.chipin.chipin.dto.PaymentVerificationResponseDTO;
import com.chipin.chipin.dto.SubmitVerificationRequest;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.GroupService;
import com.chipin.chipin.service.PaymentVerificationService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
    private final CurrentUserAdvice userAdvice;
    private final BillWorkspaceService workspaces;
    private final GroupService groupService;

    @Autowired
    public PaymentVerificationController(PaymentVerificationService verificationService,
                                         DebtSimplificationService debtService,
                                         VerificationAuthorizationService authService,
                                         CurrentUserAdvice userAdvice,
                                         BillWorkspaceService workspaces,
                                         @Autowired(required = false) GroupService groupService) {
        this.verificationService = verificationService;
        this.debtService = debtService;
        this.authService = authService;
        this.userAdvice = userAdvice;
        this.workspaces = workspaces;
        this.groupService = groupService;
    }

    public PaymentVerificationController(PaymentVerificationService verificationService,
                                         DebtSimplificationService debtService,
                                         VerificationAuthorizationService authService,
                                         CurrentUserAdvice userAdvice) {
        this(verificationService, debtService, authService, userAdvice, null, null);
    }

    public PaymentVerificationController(PaymentVerificationService verificationService,
                                         DebtSimplificationService debtService,
                                         VerificationAuthorizationService authService) {
        this(verificationService, debtService, authService, null, null, null);
    }

    private BillWorkspace resolveWorkspace(HttpSession session, String effectiveUser) {
        if (workspaces == null || userAdvice == null) {
            return new BillWorkspace(DEFAULT_GROUP_ID, DEMO_MEMBERS);
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), effectiveUser);
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(effectiveUser)) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        return ws;
    }

    private boolean isWorkspaceAdmin(BillWorkspace ws, String effectiveUser) {
        if (ws.groupId().startsWith("grp_") && groupService != null) {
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

    private PaymentVerification requireVerificationInWorkspace(Long id, BillWorkspace ws) {
        if (workspaces == null) {
            return null;
        }
        PaymentVerification pv = verificationService.getVerificationById(id);
        if (!ws.groupId().equalsIgnoreCase(pv.getGroupId())) {
            throw new SecurityException("Access denied: payment claim #" + id + " belongs to another group.");
        }
        return pv;
    }

    @GetMapping
    public String viewVerificationsPage(@RequestParam(required = false) String currentUser,
                                        @RequestParam(required = false) String prefillFrom,
                                        @RequestParam(required = false) String prefillTo,
                                        @RequestParam(required = false) BigDecimal prefillAmount,
                                        HttpSession session,
                                        Model model) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }

        BillWorkspace ws = resolveWorkspace(session, effectiveUser);
        boolean isAdmin = isWorkspaceAdmin(ws, effectiveUser);

        List<PaymentVerificationResponseDTO> pendingForMe = verificationService
                .getPendingVerificationsForReceiver(ws.groupId(), effectiveUser).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, effectiveUser, isAdmin))
                .toList();

        List<PaymentVerificationResponseDTO> myClaims = verificationService
                .getClaimsByDebtor(ws.groupId(), effectiveUser).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, effectiveUser, isAdmin))
                .toList();

        List<PaymentVerificationResponseDTO> disputedClaims = verificationService
                .getDisputedVerifications(ws.groupId()).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, effectiveUser, isAdmin))
                .toList();

        List<PaymentVerificationResponseDTO> allHistory = verificationService
                .getAllVerificationsForGroup(ws.groupId()).stream()
                .map(pv -> PaymentVerificationResponseDTO.fromEntity(pv, effectiveUser, isAdmin))
                .toList();

        model.addAttribute("currentUser", effectiveUser);
        model.addAttribute("members", ws.members());
        model.addAttribute("isAdmin", isAdmin);
        model.addAttribute("pendingForMe", pendingForMe);
        model.addAttribute("myClaims", myClaims);
        model.addAttribute("disputedClaims", disputedClaims);
        model.addAttribute("allHistory", allHistory);
        model.addAttribute("simplifiedDebts", debtService.getOverview(ws.groupId(), ws.members()).getSimplifiedPayments());

        // Prefill values from Debts page "Verify payment" action button (debtor locked to logged-in user)
        model.addAttribute("prefillFrom", effectiveUser);
        model.addAttribute("prefillTo", prefillTo);
        model.addAttribute("prefillAmount", prefillAmount);

        if (!model.containsAttribute("submitForm")) {
            SubmitVerificationRequest form = new SubmitVerificationRequest();
            form.setFromUserId(effectiveUser);
            form.setToUserId(prefillTo);
            form.setAmount(prefillAmount);
            model.addAttribute("submitForm", form);
        }
        return "verifications";
    }

    @PostMapping("/submit")
    public String submitClaim(@RequestParam("file") MultipartFile file,
                              @RequestParam(required = false) String currentUser,
                              @Valid @ModelAttribute("submitForm") SubmitVerificationRequest form,
                              BindingResult bindingResult,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }

        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Access denied: cannot act as another user.");
            return "redirect:/verifications";
        }

        if (form.getFromUserId() != null && !form.getFromUserId().isBlank()
                && !matchesAuthenticatedUser(session, form.getFromUserId())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Access denied: you cannot submit a payment claim on behalf of another user.");
            return "redirect:/verifications";
        }

        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.submitForm", bindingResult);
            redirectAttributes.addFlashAttribute("submitForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/verifications";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            if (!ws.hasMember(form.getToUserId())) {
                throw new IllegalArgumentException("Payee must be a member of the active group.");
            }
            verificationService.createVerificationRequest(
                    ws.groupId(),
                    effectiveUser,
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

        return "redirect:/verifications";
    }

    @PostMapping("/{id}/confirm")
    public String confirmPayment(@PathVariable Long id,
                                 @RequestParam(required = false) String currentUser,
                                 HttpSession session,
                                 RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/verifications";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireVerificationInWorkspace(id, ws);
            PaymentVerification confirmed = verificationService.confirmPayment(id, effectiveUser);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment confirmed! Ledger updated: " + confirmed.getFromUserId() + " paid "
                            + confirmed.getToUserId() + " ৳" + confirmed.getAmount() + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications";
    }

    @PostMapping("/{id}/reject")
    public String rejectPayment(@PathVariable Long id,
                                @RequestParam(required = false) String currentUser,
                                @RequestParam String rejectionReason,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/verifications";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireVerificationInWorkspace(id, ws);
            verificationService.rejectPayment(id, effectiveUser, rejectionReason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment claim rejected. Ledger remains unresolved.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications";
    }

    @PostMapping("/{id}/dispute")
    public String disputeRejection(@PathVariable Long id,
                                   @RequestParam(required = false) String currentUser,
                                   @RequestParam String disputeReason,
                                   HttpSession session,
                                   RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/verifications";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireVerificationInWorkspace(id, ws);
            verificationService.disputeRejection(id, effectiveUser, disputeReason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Rejection disputed. The claim has been forwarded to group administrators for review.");
        } catch (ActiveClaimConflictException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications";
    }

    @PostMapping("/{id}/admin-resolve")
    public String adminResolve(@PathVariable Long id,
                               @RequestParam(required = false) String currentUser,
                               @RequestParam String decision,
                               @RequestParam String adminNote,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/verifications";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireVerificationInWorkspace(id, ws);
            PaymentVerification resolved = verificationService.adminResolve(id, effectiveUser, decision, adminNote);
            String action = resolved.getStatus().name().contains("CONFIRMED") ? "approved and settled" : "upheld as rejected";
            redirectAttributes.addFlashAttribute("successMessage",
                    "Administrator decision recorded: Dispute " + action + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/verifications";
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<Resource> streamEvidence(@PathVariable Long id,
                                                   @RequestParam(required = false) String currentUser,
                                                   HttpSession session) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            PaymentVerification pv = verificationService.getVerificationById(id);
            if (workspaces != null && !ws.groupId().equalsIgnoreCase(pv.getGroupId())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
            Resource resource = verificationService.loadEvidenceResource(id, effectiveUser);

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
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } catch (Exception e) {
            return ResponseEntity.notFound().build();
        }
    }

    private String resolveAuthenticatedUser(HttpSession session) {
        if (session == null) {
            return null;
        }
        if (userAdvice != null) {
            String resolved = userAdvice.resolveCurrentUser(session);
            if (resolved != null && !resolved.isBlank() && !"Guest".equalsIgnoreCase(resolved)) {
                return resolved.trim();
            }
        }
        Object displayName = session.getAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME);
        if (displayName != null && !displayName.toString().isBlank()) {
            return displayName.toString().trim();
        }
        Object username = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
        if (username != null && !username.toString().isBlank()) {
            return username.toString().trim();
        }
        return null;
    }

    private boolean matchesAuthenticatedUser(HttpSession session, String candidate) {
        if (session == null || candidate == null || candidate.isBlank()) {
            return false;
        }
        String cleanCandidate = candidate.trim();
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser != null && effectiveUser.equalsIgnoreCase(cleanCandidate)) {
            return true;
        }
        Object displayName = session.getAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME);
        if (displayName != null && displayName.toString().trim().equalsIgnoreCase(cleanCandidate)) {
            return true;
        }
        Object username = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
        return username != null && username.toString().trim().equalsIgnoreCase(cleanCandidate);
    }
}
