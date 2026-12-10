package com.chipin.chipin.controller;

import com.chipin.chipin.service.AnomalyService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
import java.util.List;

// Feature 18: admin review page. Decisions are made by AnomalyService, never here.
@Controller
@RequestMapping("/anomalies")
public class AnomalyController {

    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final AnomalyService anomalies;

    public AnomalyController(AnomalyService anomalies) {
        this.anomalies = anomalies;
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "Mufliha") String currentUser, Model model) {
        model.addAttribute("openFlags", anomalies.openFlags());
        model.addAttribute("dismissedCounts", anomalies.dismissedCountsByRule());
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
}