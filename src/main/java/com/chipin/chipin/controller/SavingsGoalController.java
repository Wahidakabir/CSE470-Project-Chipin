package com.chipin.chipin.controller;

import com.chipin.chipin.dto.ContributionPlanResponseDTO;
import com.chipin.chipin.dto.ContributionResponseDTO;
import com.chipin.chipin.dto.GoalResponseDTO;
import com.chipin.chipin.model.GoalStatus;
import com.chipin.chipin.model.SavingsGoal;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.ContributionPlanService;
import com.chipin.chipin.service.ContributionService;
import com.chipin.chipin.service.GoalService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Thymeleaf Web Controller for Feature 15: Collaborative Savings Goals and Milestone Tracking.
 * Scoped dynamically to the authenticated user and active workspace.
 */
@Controller
@RequestMapping({"/savings", "/goals"})
public class SavingsGoalController {

    private final GoalService goalService;
    private final ContributionPlanService contributionPlanService;
    private final ContributionService contributionService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    @Autowired
    public SavingsGoalController(GoalService goalService,
                                 ContributionPlanService contributionPlanService,
                                 ContributionService contributionService,
                                 BillWorkspaceService workspaces,
                                 CurrentUserAdvice userAdvice) {
        this.goalService = goalService;
        this.contributionPlanService = contributionPlanService;
        this.contributionService = contributionService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public SavingsGoalController(GoalService goalService,
                                 ContributionPlanService contributionPlanService,
                                 ContributionService contributionService) {
        this(goalService, contributionPlanService, contributionService, null, null);
    }

    private String resolveAuthenticatedUser(HttpSession session, String paramUser) {
        if (userAdvice == null) {
            return (paramUser != null && !paramUser.isBlank()) ? paramUser.trim() : "Mufliha";
        }
        String resolved = session != null ? userAdvice.resolveCurrentUser(session) : null;
        if (resolved == null || resolved.isBlank() || "Guest".equalsIgnoreCase(resolved)) {
            return null;
        }
        return resolved.trim();
    }

    private boolean isSpoofedUser(HttpSession session, String paramUser) {
        if (userAdvice == null || paramUser == null || paramUser.isBlank()) {
            return false;
        }
        String effective = resolveAuthenticatedUser(session, null);
        if (effective != null && effective.equalsIgnoreCase(paramUser.trim())) {
            return false;
        }
        Object username = session != null ? session.getAttribute(CurrentUserAdvice.SESSION_USERNAME) : null;
        return username == null || !username.toString().trim().equalsIgnoreCase(paramUser.trim());
    }

    private BillWorkspace resolveWorkspace(HttpSession session, String effectiveUser) {
        if (workspaces == null || userAdvice == null) {
            return new BillWorkspace(DEFAULT_GROUP_ID, DEMO_MEMBERS);
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), effectiveUser);
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(effectiveUser)) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        return ws;
    }

    private SavingsGoal requireGoalInWorkspace(Long goalId, BillWorkspace ws) {
        SavingsGoal goal = goalService.getGoalEntityById(goalId);
        if (!ws.groupId().equalsIgnoreCase(goal.getGroupId())) {
            throw new SecurityException("Access denied: savings goal #" + goalId + " belongs to another group.");
        }
        return goal;
    }

    @GetMapping
    public String viewSavingsPage(@RequestParam(required = false) String currentUser,
                                  @RequestParam(required = false) Long goalId,
                                  HttpSession session,
                                  Model model) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }

        List<GoalResponseDTO> allGoals = new ArrayList<>();
        List<String> members = DEMO_MEMBERS;
        GoalResponseDTO selectedGoal = null;
        List<ContributionPlanResponseDTO> plans = new ArrayList<>();
        List<ContributionResponseDTO> contributions = new ArrayList<>();

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            members = ws.members();
            allGoals = goalService.getGoalsByGroupId(ws.groupId());

            if (goalId != null) {
                selectedGoal = allGoals.stream()
                        .filter(g -> g.getId().equals(goalId))
                        .findFirst()
                        .orElse(null);
                if (selectedGoal == null) {
                    model.addAttribute("errorMessage", "Access denied or savings goal not found in your active group.");
                }
            }
            if (selectedGoal == null && !allGoals.isEmpty()) {
                selectedGoal = allGoals.stream()
                        .filter(g -> g.getStatus() == GoalStatus.ACTIVE)
                        .findFirst()
                        .orElse(allGoals.get(0));
            }

            if (selectedGoal != null) {
                plans = contributionPlanService.getPlanDTOsByGoalId(selectedGoal.getId());
                contributions = contributionService.getContributionDTOsByGoalId(selectedGoal.getId());
            }
        } catch (Exception ex) {
            model.addAttribute("errorMessage", "Could not load savings goals: " + ex.getMessage());
        }

        model.addAttribute("goals", allGoals);
        model.addAttribute("selectedGoal", selectedGoal);
        model.addAttribute("plans", plans);
        model.addAttribute("contributions", contributions);
        model.addAttribute("members", members);
        model.addAttribute("currentUser", effectiveUser);
        model.addAttribute("today", LocalDate.now());

        return "savings";
    }

    @PostMapping("/create")
    public String createGoal(@RequestParam(required = false) String currentUser,
                             @RequestParam String title,
                             @RequestParam(required = false) String description,
                             @RequestParam BigDecimal targetAmount,
                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate deadline,
                             HttpSession session,
                             RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/savings";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            SavingsGoal goal = goalService.createGoal(ws.groupId(), effectiveUser, title,
                    description, targetAmount, deadline);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Savings goal '" + goal.getTitle() + "' created successfully with target ৳" + goal.getTargetAmount() + "!");
            return "redirect:/savings?goalId=" + goal.getId();
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/savings";
        }
    }

    @PostMapping("/plans/set")
    public String setPlan(@RequestParam(required = false) String currentUser,
                          @RequestParam Long goalId,
                          @RequestParam String memberId,
                          @RequestParam BigDecimal plannedAmount,
                          HttpSession session,
                          RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/savings";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireGoalInWorkspace(goalId, ws);
            if (!ws.hasMember(memberId)) {
                throw new IllegalArgumentException("Member must belong to the active group.");
            }
            contributionPlanService.setOrUpdatePlan(goalId, memberId, memberId, plannedAmount);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Pledge recorded for " + memberId + ": ৳" + plannedAmount + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/savings?goalId=" + goalId;
    }

    @PostMapping("/contributions/record")
    public String recordContribution(@RequestParam(required = false) String currentUser,
                                     @RequestParam Long goalId,
                                     @RequestParam String memberId,
                                     @RequestParam BigDecimal amount,
                                     @RequestParam(required = false) String note,
                                     HttpSession session,
                                     RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/savings";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireGoalInWorkspace(goalId, ws);
            if (!ws.hasMember(memberId)) {
                throw new IllegalArgumentException("Contributor must be a member of the active group.");
            }
            contributionService.recordContribution(goalId, memberId, memberId, amount, note);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Contribution recorded: " + memberId + " contributed ৳" + amount + "!");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/savings?goalId=" + goalId;
    }
}
