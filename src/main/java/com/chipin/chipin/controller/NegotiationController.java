package com.chipin.chipin.controller;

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

    public NegotiationController(NegotiationService negotiationService, CurrentUserAdvice userAdvice) {
        this.negotiationService = negotiationService;
        this.userAdvice = userAdvice;
    }

    @GetMapping
    public String viewPage(HttpSession session, Model model) {
        String currentUser = userAdvice.resolveCurrentUser(session);
        String workspaceId = userAdvice.resolveGroupId(session);
        List<NegotiationThread> threads = negotiationService.getThreads(workspaceId);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", List.of(currentUser));
        model.addAttribute("threads", threads);
        return "negotiations";
    }

    @PostMapping("/create")
    public String createThread(HttpSession session,
                               @RequestParam String expenseTitle,
                               @RequestParam BigDecimal disputedAmount,
                               @RequestParam BigDecimal proposedShare,
                               @RequestParam(required = false) String receiptRef,
                               @RequestParam(required = false) String openingNote,
                               RedirectAttributes ra) {
        try {
            String actor = userAdvice.resolveCurrentUser(session);
            negotiationService.startThread(userAdvice.resolveGroupId(session), actor, expenseTitle,
                    disputedAmount, proposedShare, receiptRef, openingNote);
            ra.addFlashAttribute("successMessage", "Negotiation started for '" + expenseTitle + "'.");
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
            negotiationService.postMessage(id, userAdvice.resolveCurrentUser(session), body, counterOffer);
            ra.addFlashAttribute("successMessage", "Message posted.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/negotiations";
    }

    @PostMapping("/{id}/resolve")
    public String resolve(@PathVariable Long id,
                          @RequestParam String decision,
                          RedirectAttributes ra) {
        try {
            negotiationService.resolveThread(id, decision);
            ra.addFlashAttribute("successMessage", "Negotiation marked as " + decision + ".");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/negotiations";
    }
}