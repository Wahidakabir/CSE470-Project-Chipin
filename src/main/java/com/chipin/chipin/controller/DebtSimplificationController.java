package com.chipin.chipin.controller;

import com.chipin.chipin.model.DebtSettlement;
import com.chipin.chipin.model.RoundUpSaving;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.RoundUpService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

// Feature 1: Debt Simplification Engine with Graph Visualization
// The signed-in member, group and members come from the login session, never from the URL or a fixed list.
@Controller
@RequestMapping("/debts")
public class DebtSimplificationController {

    private final DebtSimplificationService debtService;
    private final RoundUpService roundUpService;

    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public DebtSimplificationController(DebtSimplificationService debtService,
                                        RoundUpService roundUpService,
                                        BillWorkspaceService workspaces,
                                        CurrentUserAdvice userAdvice) {
        this.debtService = debtService;
        this.roundUpService = roundUpService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewDebtsPage(HttpSession session, Model model) {
        BillWorkspace ws = workspace(session);
        model.addAttribute("overview", debtService.getOverview(ws.groupId(), ws.members()));
        model.addAttribute("members", ws.members());
        model.addAttribute("undoablePaymentId", debtService.undoablePaymentId(ws.groupId()));
        return "debts";
    }

    @PostMapping("/settle")
    public String recordPayment(@RequestParam String fromUserId,
                                @RequestParam String toUserId,
                                @RequestParam BigDecimal amount,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspace(session);
            if (!ws.hasMember(fromUserId) || !ws.hasMember(toUserId)) {
                throw new IllegalArgumentException("Both people must be members of this group.");
            }
            DebtSettlement payment = debtService.recordPayment(
                    ws.groupId(), fromUserId, toUserId, amount, userAdvice.resolveCurrentUser(session));
            String message = "Payment recorded: " + fromUserId + " paid " + toUserId + " ৳" + amount + ".";
            Optional<RoundUpSaving> saving = roundUpService.findForSettlement(payment.getId());
            if (saving.isPresent()) {
                message += " Round-up saved ৳" + saving.get().getTotalSaved()
                        + " to " + saving.get().getDestinationName() + ".";
            }
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/debts";
    }

    @PostMapping("/settle-all")
    public String settleAll(HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspace(session);
            List<DebtSettlement> payments = debtService.settleAll(
                    ws.groupId(), ws.members(), userAdvice.resolveCurrentUser(session));
            BigDecimal saved = BigDecimal.ZERO;
            for (DebtSettlement payment : payments) {
                Optional<RoundUpSaving> saving = roundUpService.findForSettlement(payment.getId());
                if (saving.isPresent()) {
                    saved = saved.add(saving.get().getTotalSaved());
                }
            }
            String message = payments.size() + " payment(s) recorded. The group is all settled up!";
            if (saved.signum() > 0) {
                message += " Round-up saved ৳" + saved + " in total.";
            }
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/debts";
    }

    @PostMapping("/settlements/{id}/undo")
    public String undoPayment(@PathVariable Long id, HttpSession session,
                              RedirectAttributes redirectAttributes) {
        try {
            DebtSettlement undone = debtService.undoPayment(workspace(session).groupId(), id);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Undone: " + undone.getFromUserId() + " paying " + undone.getToUserId() + " ৳"
                            + undone.getAmount() + ". Any round-up from it was removed too.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/debts";
    }
}
