package com.chipin.chipin.controller;

import com.chipin.chipin.service.AccountStatusService;
import com.chipin.chipin.service.AnomalyService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.List;

// Feature 18: admin review page. Decisions are made by services, never here.
@Controller
@RequestMapping("/anomalies")
public class AnomalyController {

    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final AnomalyService anomalies;
    private final AccountStatusService accounts;

    public AnomalyController(AnomalyService anomalies, AccountStatusService accounts) {
        this.anomalies = anomalies;
        this.accounts = accounts;
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "Mufliha") String currentUser, Model model) {
        model.addAttribute("openFlags", anomalies.openFlags());
        model.addAttribute("dismissedCounts", anomalies.dismissedCountsByRule());
        model.addAttribute("statuses", accounts.statusTable(DEMO_MEMBERS));
        model.addAttribute("pendingBans", accounts.pendingBanRequests());
        model.addAttribute("isAdmin", anomalies.isAdmin(currentUser));
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        return "anomalies";
    }

    @PostMapping("/{id}/confirm")
    public String confirm(@PathVariable Long id, @RequestParam String currentUser,
                          @RequestParam String note, RedirectAttributes redirect) {
        try {
            anomalies.confirm(id, currentUser, note);
            redirect.addFlashAttribute("successMessage", "Flag confirmed. The member's trust score was updated.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies?currentUser=" + currentUser;
    }

    @PostMapping("/{id}/dismiss")
    public String dismiss(@PathVariable Long id, @RequestParam String currentUser,
                          @RequestParam String note, RedirectAttributes redirect) {
        try {
            anomalies.dismiss(id, currentUser, note);
            redirect.addFlashAttribute("successMessage", "Flag dismissed. It will not be raised again.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies?currentUser=" + currentUser;
    }

    @PostMapping("/users/suspend")
    public String suspend(@RequestParam String userId, @RequestParam String reason,
                          @RequestParam String currentUser, RedirectAttributes redirect) {
        try {
            accounts.suspend(currentUser, userId, reason);
            redirect.addFlashAttribute("successMessage", userId + " is suspended. This can be reversed.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies?currentUser=" + currentUser;
    }

    @PostMapping("/users/reinstate")
    public String reinstate(@RequestParam String userId, @RequestParam String note,
                            @RequestParam String currentUser, RedirectAttributes redirect) {
        try {
            accounts.reinstate(currentUser, userId, note);
            redirect.addFlashAttribute("successMessage", userId + " is reinstated.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies?currentUser=" + currentUser;
    }

    @PostMapping("/users/ban-request")
    public String requestBan(@RequestParam String userId, @RequestParam Long flagId,
                             @RequestParam String reason, @RequestParam String currentUser,
                             RedirectAttributes redirect) {
        try {
            accounts.requestBan(currentUser, userId, flagId, reason);
            redirect.addFlashAttribute("successMessage",
                    "Ban requested. A second member must approve it before it takes effect.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies?currentUser=" + currentUser;
    }

    @PostMapping("/users/ban-approve")
    public String approveBan(@RequestParam Long requestId, @RequestParam String note,
                             @RequestParam String currentUser, RedirectAttributes redirect) {
        try {
            accounts.approveBan(currentUser, requestId, note);
            redirect.addFlashAttribute("successMessage", "Ban approved. The account is now banned.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies?currentUser=" + currentUser;
    }
}