package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.model.NegotiationThread;
import com.chipin.chipin.service.NegotiationService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.util.List;

@Controller
@RequestMapping("/negotiations")
public class NegotiationController {

    private final NegotiationService negotiationService;
    private final CurrentUserAdvice userAdvice;

    private final BillWorkspaceService workspaces;

    public NegotiationController(NegotiationService negotiationService, CurrentUserAdvice userAdvice,
                 BillWorkspaceService workspaces) {
        this.workspaces = workspaces;
        this.negotiationService = negotiationService;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    // Throws unless the signed-in user belongs to the active group.
    private String actor(HttpSession session) {
        return workspace(session).requireMember(userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewPage(HttpSession session, Model model) {
        String currentUser = userAdvice.resolveCurrentUser(session);
        BillWorkspace ws = workspace(session);
        String workspaceId = ws.groupId();
        List<NegotiationThread> threads = negotiationService.getThreads(workspaceId);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", ws.members());
        model.addAttribute("threads", threads);
        model.addAttribute("expenses", negotiationService.negotiableExpenses(workspaceId, currentUser));
        return "negotiations";
    }

    @PostMapping("/create")
    public String createThread(HttpSession session,
                               @RequestParam Long expenseId,
                               @RequestParam BigDecimal proposedShare,
                               @RequestParam(required = false) String receiptRef,
                               @RequestParam(required = false) String openingNote,
                               RedirectAttributes ra) {
        try {
            String actor = actor(session);
            negotiationService.startThread(workspace(session).groupId(), actor, expenseId,
                    proposedShare, receiptRef, openingNote);
            ra.addFlashAttribute("successMessage", "Negotiation started.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/negotiations";
    }

    @PostMapping("/{id}/message")
    public String addMessage(@PathVariable Long id,
                             HttpSession session,
                             @RequestParam String body,
                             @RequestParam(required = false) BigDecimal counterOffer,
                             RedirectAttributes ra) {
        try {
            String actor = actor(session);
            negotiationService.postMessage(id, workspace(session).groupId(), actor, body, counterOffer);
            ra.addFlashAttribute("successMessage", "Message posted.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/negotiations";
    }

    @PostMapping("/{id}/resolve")
    public String resolve(@PathVariable Long id,
                          @RequestParam String decision,
                          @RequestParam(required = false) BigDecimal seenShare,
                          HttpSession session,
                          RedirectAttributes ra) {
        try {
            String actor = actor(session);
            if ("ACCEPTED".equals(decision)) {
                negotiationService.accept(id, workspace(session).groupId(), actor, seenShare);
                ra.addFlashAttribute("successMessage", "Offer accepted. The debts have been updated.");
            } else {
                negotiationService.reject(id, workspace(session).groupId(), actor);
                ra.addFlashAttribute("successMessage", "Negotiation closed. Nothing changed.");
            }
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/negotiations";
    }
}
