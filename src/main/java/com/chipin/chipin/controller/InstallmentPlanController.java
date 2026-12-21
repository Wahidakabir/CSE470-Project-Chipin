package com.chipin.chipin.controller;

import com.chipin.chipin.dto.InstallmentPlanResponseDTO;
import com.chipin.chipin.dto.RequestInstallmentPlanRequest;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.InstallmentFrequency;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentPlanStatus;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.InstallmentPlanService;
import com.chipin.chipin.service.PaymentVerificationService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

/**
 * MVC controller for Feature 13: Installment-Based Debt Repayment System.
 * Resolves the acting user and active workspace from the authenticated session.
 */
@Controller
@RequestMapping("/installments")
public class InstallmentPlanController {

    private final InstallmentPlanService installmentPlanService;
    private final DebtSimplificationService debtService;
    private final PaymentVerificationService verificationService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public InstallmentPlanController(InstallmentPlanService installmentPlanService,
                                     DebtSimplificationService debtService,
                                     PaymentVerificationService verificationService,
                                     BillWorkspaceService workspaces,
                                     CurrentUserAdvice userAdvice) {
        this.installmentPlanService = installmentPlanService;
        this.debtService = debtService;
        this.verificationService = verificationService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public InstallmentPlanController(InstallmentPlanService installmentPlanService,
                                     DebtSimplificationService debtService,
                                     PaymentVerificationService verificationService) {
        this(installmentPlanService, debtService, verificationService, null, null);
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
        String clean = candidate.trim();
        String effective = resolveAuthenticatedUser(session);
        if (effective != null && effective.equalsIgnoreCase(clean)) {
            return true;
        }
        Object displayName = session.getAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME);
        if (displayName != null && displayName.toString().trim().equalsIgnoreCase(clean)) {
            return true;
        }
        Object username = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
        return username != null && username.toString().trim().equalsIgnoreCase(clean);
    }

    private BillWorkspace resolveWorkspace(HttpSession session, String effectiveUser) {
        if (workspaces == null || userAdvice == null) {
            return new BillWorkspace(BillWorkspace.DEMO_GROUP_ID, List.of("Afifa", "Mufliha", "Musarrat", "Sayma"));
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), effectiveUser);
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(effectiveUser)) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        return ws;
    }

    @GetMapping
    public String viewInstallmentsPage(@RequestParam(required = false) String currentUser,
                                       @RequestParam(required = false) String prefillTo,
                                       @RequestParam(required = false) BigDecimal prefillAmount,
                                       HttpSession session,
                                       Model model) {
        String safeUser = resolveAuthenticatedUser(session);
        if (safeUser == null) {
            return "redirect:/login";
        }

        List<InstallmentPlanResponseDTO> pendingForCreditor = Collections.emptyList();
        List<InstallmentPlanResponseDTO> activePlans = Collections.emptyList();
        List<InstallmentPlanResponseDTO> historyPlans = Collections.emptyList();
        List<InstallmentPlanResponseDTO> myPendingRequests = Collections.emptyList();
        List<String> members = List.of(safeUser);
        Object overview = null;

        try {
            BillWorkspace ws = resolveWorkspace(session, safeUser);
            members = ws.members();
            List<InstallmentPlanResponseDTO> allPlans = installmentPlanService.getPlanDtosForGroup(ws.groupId(), safeUser);
            if (allPlans != null) {
                pendingForCreditor = allPlans.stream()
                        .filter(p -> p.getStatus() == InstallmentPlanStatus.PENDING_APPROVAL
                                && safeUser.equalsIgnoreCase(p.getToUserId()))
                        .toList();

                activePlans = allPlans.stream()
                        .filter(p -> p.getStatus() == InstallmentPlanStatus.ACTIVE)
                        .toList();

                historyPlans = allPlans.stream()
                        .filter(p -> p.getStatus() == InstallmentPlanStatus.COMPLETED
                                || p.getStatus() == InstallmentPlanStatus.REJECTED
                                || p.getStatus() == InstallmentPlanStatus.CANCELLED)
                        .toList();

                myPendingRequests = allPlans.stream()
                        .filter(p -> p.getStatus() == InstallmentPlanStatus.PENDING_APPROVAL
                                && safeUser.equalsIgnoreCase(p.getFromUserId()))
                        .toList();
            }
            try {
                overview = debtService.getOverview(ws.groupId(), ws.members());
            } catch (Exception ignored) {
            }
        } catch (Exception ex) {
            model.addAttribute("errorMessage", "Could not load installment plans: " + ex.getMessage());
        }

        model.addAttribute("currentUser", safeUser);
        model.addAttribute("members", members);
        model.addAttribute("frequencies", InstallmentFrequency.values());
        model.addAttribute("pendingForCreditor", pendingForCreditor);
        model.addAttribute("myPendingRequests", myPendingRequests);
        model.addAttribute("activePlans", activePlans);
        model.addAttribute("historyPlans", historyPlans);
        model.addAttribute("overview", overview);

        if (!model.containsAttribute("planForm")) {
            RequestInstallmentPlanRequest form = new RequestInstallmentPlanRequest();
            form.setFromUserId(safeUser);
            form.setToUserId(prefillTo);
            form.setTotalDebtAmount(prefillAmount);
            form.setFrequency(InstallmentFrequency.MONTHLY);
            form.setFirstDueDate(LocalDate.now().plusMonths(1));
            model.addAttribute("planForm", form);
        }
        return "installments";
    }

    @PostMapping("/request")
    public String requestInstallmentPlan(@RequestParam(required = false) String currentUser,
                                         @Valid @ModelAttribute("planForm") RequestInstallmentPlanRequest form,
                                         BindingResult bindingResult,
                                         HttpSession session,
                                         RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        if (form.getFromUserId() != null && !form.getFromUserId().isBlank()
                && !matchesAuthenticatedUser(session, form.getFromUserId())) {
            redirectAttributes.addFlashAttribute("errorMessage",
                    "Access denied: you cannot request an installment plan on behalf of another user.");
            return "redirect:/installments";
        }
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.planForm", bindingResult);
            redirectAttributes.addFlashAttribute("planForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/installments";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            if (!ws.hasMember(form.getToUserId())) {
                throw new IllegalArgumentException("Creditor must be a member of the active group.");
            }
            InstallmentPlan created = installmentPlanService.requestPlan(
                    ws.groupId(),
                    effectiveUser,
                    effectiveUser,
                    form.getToUserId(),
                    form.getProposedInstallmentAmount(),
                    form.getFrequency(),
                    form.getFirstDueDate(),
                    form.getNote()
            );
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + created.getId() + " requested for ৳"
                            + created.getTotalDebtSnapshot() + " ("
                            + "৳" + created.getProposedInstallmentAmount() + " "
                            + created.getFrequency().name().toLowerCase() + "). Awaiting approval from "
                            + created.getToUserId() + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/{planId}/approve")
    public String approvePlan(@PathVariable Long planId,
                              @RequestParam(required = false) String currentUser,
                              @RequestParam(required = false) String decisionNote,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            InstallmentPlan approved = installmentPlanService.approvePlan(ws.groupId(), planId, effectiveUser, decisionNote);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + approved.getId() + " approved and repayment schedule generated.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/{planId}/reject")
    public String rejectPlan(@PathVariable Long planId,
                             @RequestParam(required = false) String currentUser,
                             @RequestParam(required = false) String decisionNote,
                             HttpSession session,
                             RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            InstallmentPlan rejected = installmentPlanService.rejectPlan(ws.groupId(), planId, effectiveUser, decisionNote);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + rejected.getId() + " rejected.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/{planId}/cancel")
    public String cancelPlan(@PathVariable Long planId,
                             @RequestParam(required = false) String currentUser,
                             HttpSession session,
                             RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            installmentPlanService.cancelPlan(ws.groupId(), planId, effectiveUser, "Cancelled by " + effectiveUser);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + planId + " has been cancelled.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/{planId}/items/{itemId}/pay")
    public String submitInstallmentPayment(@PathVariable Long planId,
                                           @PathVariable Long itemId,
                                           @RequestParam(required = false) String currentUser,
                                           @RequestParam(required = false) BigDecimal amount,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
                                           @RequestParam String paymentMethod,
                                           @RequestParam(required = false) String transactionReference,
                                           @RequestParam(required = false) String notes,
                                           @RequestParam("file") MultipartFile file,
                                           HttpSession session,
                                           RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                    ws.groupId(), planId, itemId, effectiveUser, amount,
                    paymentDate, paymentMethod, transactionReference, notes, file
            );
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment payment claim #" + pv.getId() + " submitted for ৳" + pv.getAmount()
                            + ". Awaiting confirmation from " + pv.getToUserId() + ".");
        } catch (ActiveClaimConflictException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/{planId}/pay-remaining")
    public String submitRemainingBalancePayment(@PathVariable Long planId,
                                                @RequestParam(required = false) String currentUser,
                                                @RequestParam(required = false) BigDecimal amount,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
                                                @RequestParam String paymentMethod,
                                                @RequestParam(required = false) String transactionReference,
                                                @RequestParam(required = false) String notes,
                                                @RequestParam("file") MultipartFile file,
                                                HttpSession session,
                                                RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            PaymentVerification pv = installmentPlanService.submitRemainingBalancePayment(
                    ws.groupId(), planId, effectiveUser, amount,
                    paymentDate, paymentMethod, transactionReference, notes, file
            );
            redirectAttributes.addFlashAttribute("successMessage",
                    "Remaining balance claim #" + pv.getId() + " submitted for ৳" + pv.getAmount()
                            + ". Awaiting confirmation from " + pv.getToUserId() + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/verifications/{verificationId}/confirm")
    public String confirmLinkedVerification(@PathVariable Long verificationId,
                                            @RequestParam(required = false) String currentUser,
                                            HttpSession session,
                                            RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (currentUser != null && !currentUser.isBlank() && !matchesAuthenticatedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            PaymentVerification target = verificationService.getVerificationById(verificationId);
            if (!ws.groupId().equalsIgnoreCase(target.getGroupId())) {
                throw new SecurityException("Access denied: payment claim belongs to another group.");
            }
            PaymentVerification pv = verificationService.confirmPayment(verificationId, effectiveUser);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment claim #" + pv.getId() + " confirmed (৳" + pv.getAmount()
                            + "). Ledger and installment progress updated.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }

    @PostMapping("/verifications/{verificationId}/reject")
    public String rejectLinkedVerification(@PathVariable Long verificationId,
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
            return "redirect:/installments";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            PaymentVerification target = verificationService.getVerificationById(verificationId);
            if (!ws.groupId().equalsIgnoreCase(target.getGroupId())) {
                throw new SecurityException("Access denied: payment claim belongs to another group.");
            }
            verificationService.rejectPayment(verificationId, effectiveUser, rejectionReason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment verification rejected. Installment balance remains unchanged.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments";
    }
}
