package com.chipin.chipin.controller;

import com.chipin.chipin.dto.InstallmentPlanResponseDTO;
import com.chipin.chipin.dto.RequestInstallmentPlanRequest;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.InstallmentFrequency;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentPlanStatus;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.InstallmentPlanService;
import com.chipin.chipin.service.PaymentVerificationService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

/**
 * MVC controller for Feature 13: Installment-Based Debt Repayment System.
 */
@Controller
@RequestMapping("/installments")
public class InstallmentPlanController {

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final InstallmentPlanService installmentPlanService;
    private final DebtSimplificationService debtService;
    private final PaymentVerificationService verificationService;

    public InstallmentPlanController(InstallmentPlanService installmentPlanService,
                                     DebtSimplificationService debtService,
                                     PaymentVerificationService verificationService) {
        this.installmentPlanService = installmentPlanService;
        this.debtService = debtService;
        this.verificationService = verificationService;
    }

    @GetMapping
    public String viewInstallmentsPage(@RequestParam(defaultValue = "Mufliha") String currentUser,
                                       @RequestParam(required = false) String prefillTo,
                                       @RequestParam(required = false) BigDecimal prefillAmount,
                                       Model model) {
        String safeUser = (currentUser != null && !currentUser.isBlank()) ? currentUser.trim() : "Mufliha";
        List<InstallmentPlanResponseDTO> pendingForCreditor = java.util.Collections.emptyList();
        List<InstallmentPlanResponseDTO> activePlans = java.util.Collections.emptyList();
        List<InstallmentPlanResponseDTO> historyPlans = java.util.Collections.emptyList();
        List<InstallmentPlanResponseDTO> myPendingRequests = java.util.Collections.emptyList();
        Object overview = null;

        try {
            List<InstallmentPlanResponseDTO> allPlans = installmentPlanService.getPlanDtosForGroup(DEFAULT_GROUP_ID, safeUser);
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
        } catch (Exception ex) {
            model.addAttribute("errorMessage", "Could not load installment plans: " + ex.getMessage());
        }

        try {
            overview = debtService.getOverview(DEFAULT_GROUP_ID, DEMO_MEMBERS);
        } catch (Exception ignored) {
        }

        model.addAttribute("currentUser", safeUser);
        model.addAttribute("members", DEMO_MEMBERS);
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
    public String requestInstallmentPlan(@RequestParam String currentUser,
                                         @Valid @ModelAttribute("planForm") RequestInstallmentPlanRequest form,
                                         BindingResult bindingResult,
                                         RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            redirectAttributes.addFlashAttribute("org.springframework.validation.BindingResult.planForm", bindingResult);
            redirectAttributes.addFlashAttribute("planForm", form);
            redirectAttributes.addFlashAttribute("errorMessage", bindingResult.getAllErrors().get(0).getDefaultMessage());
            return "redirect:/installments?currentUser=" + currentUser;
        }

        try {
            InstallmentPlan created = installmentPlanService.requestPlan(
                    DEFAULT_GROUP_ID,
                    currentUser,
                    form.getFromUserId(),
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
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/{planId}/approve")
    public String approvePlan(@PathVariable Long planId,
                              @RequestParam String currentUser,
                              @RequestParam(required = false) String decisionNote,
                              RedirectAttributes redirectAttributes) {
        try {
            InstallmentPlan approved = installmentPlanService.approvePlan(DEFAULT_GROUP_ID, planId, currentUser, decisionNote);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + approved.getId() + " approved and repayment schedule generated.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/{planId}/reject")
    public String rejectPlan(@PathVariable Long planId,
                             @RequestParam String currentUser,
                             @RequestParam(required = false) String decisionNote,
                             RedirectAttributes redirectAttributes) {
        try {
            InstallmentPlan rejected = installmentPlanService.rejectPlan(DEFAULT_GROUP_ID, planId, currentUser, decisionNote);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + rejected.getId() + " rejected.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/{planId}/cancel")
    public String cancelPlan(@PathVariable Long planId,
                             @RequestParam String currentUser,
                             RedirectAttributes redirectAttributes) {
        try {
            installmentPlanService.cancelPlan(DEFAULT_GROUP_ID, planId, currentUser, "Cancelled by " + currentUser);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Installment plan #" + planId + " has been cancelled.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/{planId}/items/{itemId}/pay")
    public String submitInstallmentPayment(@PathVariable Long planId,
                                           @PathVariable Long itemId,
                                           @RequestParam String currentUser,
                                           @RequestParam(required = false) BigDecimal amount,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
                                           @RequestParam String paymentMethod,
                                           @RequestParam(required = false) String transactionReference,
                                           @RequestParam(required = false) String notes,
                                           @RequestParam("file") MultipartFile file,
                                           RedirectAttributes redirectAttributes) {
        try {
            PaymentVerification pv = installmentPlanService.submitInstallmentPayment(
                    DEFAULT_GROUP_ID, planId, itemId, currentUser, amount,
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
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/{planId}/pay-remaining")
    public String submitRemainingBalancePayment(@PathVariable Long planId,
                                                @RequestParam String currentUser,
                                                @RequestParam(required = false) BigDecimal amount,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentDate,
                                                @RequestParam String paymentMethod,
                                                @RequestParam(required = false) String transactionReference,
                                                @RequestParam(required = false) String notes,
                                                @RequestParam("file") MultipartFile file,
                                                RedirectAttributes redirectAttributes) {
        try {
            PaymentVerification pv = installmentPlanService.submitRemainingBalancePayment(
                    DEFAULT_GROUP_ID, planId, currentUser, amount,
                    paymentDate, paymentMethod, transactionReference, notes, file
            );
            redirectAttributes.addFlashAttribute("successMessage",
                    "Remaining balance claim #" + pv.getId() + " submitted for ৳" + pv.getAmount()
                            + ". Awaiting confirmation from " + pv.getToUserId() + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/verifications/{verificationId}/confirm")
    public String confirmLinkedVerification(@PathVariable Long verificationId,
                                            @RequestParam String currentUser,
                                            RedirectAttributes redirectAttributes) {
        try {
            PaymentVerification pv = verificationService.confirmPayment(verificationId, currentUser);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment claim #" + pv.getId() + " confirmed (৳" + pv.getAmount()
                            + "). Ledger and installment progress updated.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments?currentUser=" + currentUser;
    }

    @PostMapping("/verifications/{verificationId}/reject")
    public String rejectLinkedVerification(@PathVariable Long verificationId,
                                           @RequestParam String currentUser,
                                           @RequestParam String rejectionReason,
                                           RedirectAttributes redirectAttributes) {
        try {
            verificationService.rejectPayment(verificationId, currentUser, rejectionReason);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Payment verification rejected. Installment balance remains unchanged.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/installments?currentUser=" + currentUser;
    }
}
