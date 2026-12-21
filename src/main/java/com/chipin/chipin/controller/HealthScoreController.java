package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import jakarta.servlet.http.HttpSession;
import com.chipin.chipin.service.HealthScoreService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;


@Controller
@RequestMapping({"/health-score", "/health"})
public class HealthScoreController {

    private final HealthScoreService healthScoreService;

    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public HealthScoreController(HealthScoreService healthScoreService,
                                 BillWorkspaceService workspaces,
                                 CurrentUserAdvice userAdvice) {
        this.healthScoreService = healthScoreService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewHealthScorePage(HttpSession session, Model model) {
        BillWorkspace ws = workspace(session);
        model.addAttribute("report", healthScoreService.generateReport(ws.groupId(), ws.members()));
        model.addAttribute("currentUser", userAdvice.resolveCurrentUser(session));
        model.addAttribute("members", ws.members());
        return "health-score";
    }

    @PostMapping("/budget")
    public String updateBudget(@RequestParam double monthlyBudgetLimit,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspace(session);
            ws.requireMember(userAdvice.resolveCurrentUser(session));
            healthScoreService.updateMonthlyBudget(ws.groupId(), monthlyBudgetLimit);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Monthly group budget updated to ৳" + monthlyBudgetLimit + " and health score recalculated!");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/health-score";
    }
}