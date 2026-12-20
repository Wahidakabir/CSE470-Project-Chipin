package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.SharedAssetService;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.ApplicationContext;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Feature 5: Shared Asset Co-Ownership with Usage-Based Costs and Buy-In/Buyout
// The signed-in member, group and members come from the login session, never from the URL or a fixed list.
@Controller
@RequestMapping("/assets")
public class SharedAssetController {

    private final SharedAssetService assetService;

    // Pages of two teammates' features that connect to shared assets:
    //   Feature 11 Group Budget Management (/budgets): asset running costs are saved as expenses, which a budget adds up.
    //   Feature 15 Collaborative Savings   (/savings):  a buy-in can be paid from a goal.
    // The buttons open these pages when the teammate's controller is part of this project.
    private static final String BUDGET_PATH = "/budgets";
    private static final String BUDGET_CONTROLLER_BEAN = "budgetController";
    private static final String SAVINGS_GOALS_PATH = "/savings";
    private static final String SAVINGS_GOALS_CONTROLLER_BEAN = "savingsGoalController";

    private final ApplicationContext applicationContext;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public SharedAssetController(SharedAssetService assetService, ApplicationContext applicationContext,
                                 BillWorkspaceService workspaces, CurrentUserAdvice userAdvice) {
        this.assetService = assetService;
        this.applicationContext = applicationContext;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    // Asset ids come from the URL, so every action first checks the asset is in the member's own group.
    private BillWorkspace workspaceFor(HttpSession session, Long assetId) {
        BillWorkspace ws = workspace(session);
        assetService.requireAssetInGroup(assetId, ws.groupId());
        return ws;
    }

    private void requireMember(BillWorkspace ws, String name) {
        if (!ws.hasMember(name)) {
            throw new IllegalArgumentException(name + " is not a member of this group.");
        }
    }

    // The "Group budget" and "Savings goals" buttons come here. If the teammate's page is part of
    // this project we send the person there; if not, they stay on the assets page with a short message.
    @GetMapping("/open/budget")
    public String openBudget(HttpSession session, RedirectAttributes redirectAttributes) {
        return openTeammatePage(BUDGET_PATH, BUDGET_CONTROLLER_BEAN, "Group budget (feature 11)",
                userAdvice.resolveCurrentUser(session), redirectAttributes);
    }

    @GetMapping("/open/savings-goals")
    public String openSavingsGoals(HttpSession session, RedirectAttributes redirectAttributes) {
        return openTeammatePage(SAVINGS_GOALS_PATH, SAVINGS_GOALS_CONTROLLER_BEAN, "Savings goals (feature 15)",
                userAdvice.resolveCurrentUser(session), redirectAttributes);
    }

    private String openTeammatePage(String path, String controllerBean, String featureName,
                                    String currentUser, RedirectAttributes redirectAttributes) {
        if (applicationContext.containsBean(controllerBean)) {
            // The teammate's page still reads the name from the address, so pass the signed-in name along.
            return "redirect:" + path + "?currentUser="
                    + UriUtils.encodeQueryParam(currentUser, StandardCharsets.UTF_8);
        }
        redirectAttributes.addFlashAttribute("errorMessage",
                featureName + " is not added to this project yet. This button opens it once that feature is merged.");
        return "redirect:/assets";
    }

    @GetMapping
    public String viewAssetsPage(HttpSession session, Model model) {
        BillWorkspace ws = workspace(session);
        model.addAttribute("assets", assetService.getGroupAssetViews(ws.groupId(), ws.members()));
        model.addAttribute("members", ws.members());
        model.addAttribute("today", LocalDate.now());
        return "assets";
    }

    // Every share change and cost for one asset, with the value at that time.
    @GetMapping("/{id}/history")
    public String viewAssetHistory(@PathVariable Long id, HttpSession session,
                                   Model model, RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspaceFor(session, id);
            model.addAttribute("v", assetService.getAssetView(id, ws.members()));
            model.addAttribute("members", ws.members());
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/assets";
        }
        return "asset-history";
    }

    // The form sends one "paid" amount per member, in the same order as the group's members.
    @PostMapping("/create")
    public String registerAsset(@RequestParam String name,
                                @RequestParam(required = false)
                                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate purchaseDate,
                                @RequestParam int usefulLifeMonths,
                                @RequestParam List<String> paid,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        try {
            BillWorkspace ws = workspace(session);
            Map<String, BigDecimal> contributions = new LinkedHashMap<>();
            for (int i = 0; i < ws.members().size() && i < paid.size(); i++) {
                String text = paid.get(i) == null ? "" : paid.get(i).trim();
                contributions.put(ws.members().get(i), text.isEmpty() ? BigDecimal.ZERO : new BigDecimal(text));
            }
            assetService.registerAsset(ws.groupId(), name, purchaseDate, usefulLifeMonths,
                    contributions, userAdvice.resolveCurrentUser(session));
            redirectAttributes.addFlashAttribute("successMessage",
                    "Asset registered. Ownership shares follow what each member paid.");
        } catch (NumberFormatException e) {
            redirectAttributes.addFlashAttribute("errorMessage", "Enter amounts as numbers, e.g. 6000.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/assets";
    }

    @PostMapping("/{id}/use")
    public String logUse(@PathVariable Long id, HttpSession session,
                         RedirectAttributes redirectAttributes) {
        try {
            workspaceFor(session, id);
            String me = userAdvice.resolveCurrentUser(session);
            assetService.logUse(id, me);
            redirectAttributes.addFlashAttribute("successMessage", "Use logged for " + me + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/assets";
    }

    @PostMapping("/{id}/costs")
    public String addCost(@PathVariable Long id,
                          @RequestParam String description,
                          @RequestParam BigDecimal amount,
                          @RequestParam String paidByUserId,
                          HttpSession session,
                          RedirectAttributes redirectAttributes) {
        try {
            requireMember(workspaceFor(session, id), paidByUserId);
            assetService.addCost(id, description, amount, paidByUserId);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Cost added and split. What each member owes is now on the Debts page.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/assets";
    }

    @PostMapping("/{id}/buyout")
    public String buyOut(@PathVariable Long id,
                         @RequestParam String leavingUserId,
                         HttpSession session,
                         RedirectAttributes redirectAttributes) {
        try {
            requireMember(workspaceFor(session, id), leavingUserId);
            BigDecimal buyout = assetService.buyOut(id, leavingUserId);
            redirectAttributes.addFlashAttribute("successMessage",
                    leavingUserId + " was bought out for ৳" + buyout + ". The remaining owners now owe them that on the Debts page.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/assets";
    }

    @PostMapping("/{id}/buyin")
    public String buyIn(@PathVariable Long id,
                        @RequestParam String joiningUserId,
                        @RequestParam BigDecimal sharePercent,
                        HttpSession session,
                        RedirectAttributes redirectAttributes) {
        try {
            requireMember(workspaceFor(session, id), joiningUserId);
            BigDecimal price = assetService.buyIn(id, joiningUserId, sharePercent);
            redirectAttributes.addFlashAttribute("successMessage",
                    joiningUserId + " joined for ৳" + price + ". They now owe the existing owners that on the Debts page.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/assets";
    }
}
