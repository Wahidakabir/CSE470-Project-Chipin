package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import jakarta.servlet.http.HttpSession;
import com.chipin.chipin.model.EmergencyExpense;
import com.chipin.chipin.service.EmergencyService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

@Controller
@RequestMapping("/emergency")
public class EmergencyController {

    private final EmergencyService emergencyService;

    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public EmergencyController(EmergencyService emergencyService,
                               BillWorkspaceService workspaces,
                               CurrentUserAdvice userAdvice) {
        this.emergencyService = emergencyService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewEmergencyPage(HttpSession session, Model model) {
        fillModel(model, session);
        model.addAttribute("newEmergency", new EmergencyExpense());
        return "emergency";
    }

    @PostMapping("/create")
    public String createEmergency(@Valid @ModelAttribute("newEmergency") EmergencyExpense newEmergency,
                                  BindingResult bindingResult,
                                  HttpSession session,
                                  Model model,
                                  RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            fillModel(model, session);
            return "emergency";
        }

        try {
            BillWorkspace ws = workspace(session);
            String actor = ws.requireMember(userAdvice.resolveCurrentUser(session));
            emergencyService.createEmergency(newEmergency, ws.groupId(), actor);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Emergency alert raised! Voting bypassed for instant member contributions.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/emergency";
    }

    @PostMapping("/{id}/contribute")
    public String contributeToEmergency(@PathVariable Long id,
                                        HttpSession session,
                                        @RequestParam double amount,
                                        RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspace(session);
            String actor = ws.requireMember(userAdvice.resolveCurrentUser(session));
            emergencyService.contribute(id, ws.groupId(), actor, amount);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Instant contribution of ৳" + amount + " recorded from " + actor + "!");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/emergency";
    }

    private void fillModel(Model model, HttpSession session) {
        BillWorkspace ws = workspace(session);
        List<EmergencyExpense> emergencies = emergencyService.getGroupEmergencies(ws.groupId());
        model.addAttribute("emergencies", emergencies);
        model.addAttribute("contributionsMap", emergencyService.getContributionsMap(emergencies));
        model.addAttribute("currentUser", userAdvice.resolveCurrentUser(session));
        model.addAttribute("members", ws.members());
    }
}
