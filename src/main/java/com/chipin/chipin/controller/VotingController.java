package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import jakarta.servlet.http.HttpSession;
import com.chipin.chipin.model.ExpenseProposal;
import com.chipin.chipin.service.VotingService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/voting")
public class VotingController {

    private final VotingService votingService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public VotingController(VotingService votingService,
                            BillWorkspaceService workspaces,
                            CurrentUserAdvice userAdvice) {
        this.votingService = votingService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String showPage(HttpSession session, Model model) {
        ExpenseProposal blank = new ExpenseProposal();
        blank.setApprovalRule("MAJORITY");
        fillModel(model, session, blank);
        return "voting";
    }

    @PostMapping("/create")
    public String create(HttpSession session,
                         @Valid @ModelAttribute("newProposal") ExpenseProposal newProposal,
                         BindingResult result,
                         Model model,
                         RedirectAttributes redirect) {
        if (result.hasErrors()) {
            fillModel(model, session, newProposal);
            return "voting";
        }
        try {
            BillWorkspace ws = workspace(session);
            String actor = ws.requireMember(userAdvice.resolveCurrentUser(session));
            ExpenseProposal saved = votingService.createProposal(newProposal, ws.groupId(), actor, ws.members());
            if ("APPROVED".equals(saved.getStatus())) {
                redirect.addFlashAttribute("successMessage",
                        "Under ৳" + (int) votingService.getSpendingApprovalLimit()
                                + ", so it was added to the ledger without a vote.");
            } else {
                redirect.addFlashAttribute("successMessage",
                        "Proposal submitted. Your YES vote has been counted.");
            }
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/voting";
    }

    @PostMapping("/{id}/vote")
    public String vote(@PathVariable Long id,
                       HttpSession session,
                       @RequestParam String choice,
                       RedirectAttributes redirect) {
        try {
            BillWorkspace ws = workspace(session);
            String actor = ws.requireMember(userAdvice.resolveCurrentUser(session));
            ExpenseProposal p = votingService.castVote(id, ws.groupId(), actor, choice, ws.members());
            String msg = switch (p.getStatus()) {
                case "APPROVED" -> "Approved! The expense was added to the group ledger.";
                case "REJECTED" -> "The proposal was rejected.";
                default -> "Your vote was recorded.";
            };
            redirect.addFlashAttribute("successMessage", msg);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/voting";
    }

    private void fillModel(Model model, HttpSession session, ExpenseProposal newProposal) {
        BillWorkspace ws = workspace(session);
        model.addAttribute("currentUser", userAdvice.resolveCurrentUser(session));
        model.addAttribute("members", ws.members());
        model.addAttribute("proposals", votingService.getGroupProposals(ws.groupId()));
        model.addAttribute("approvalLimit", votingService.getSpendingApprovalLimit());
        model.addAttribute("newProposal", newProposal);
    }
}