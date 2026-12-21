package com.chipin.chipin.controller;

import com.chipin.chipin.dto.CategoryResponseDTO;
import com.chipin.chipin.model.BudgetCategory;
import com.chipin.chipin.model.BudgetExpense;
import com.chipin.chipin.model.BudgetStatus;
import com.chipin.chipin.model.GroupBudget;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.BudgetExpenseService;
import com.chipin.chipin.service.BudgetService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Thymeleaf Web Controller for Feature 11: Group Budget Management System.
 * Renders server-side HTML views scoped to the authenticated user and active workspace.
 */
@Controller
@RequestMapping("/budgets")
public class BudgetController {

    private final BudgetService budgetService;
    private final BudgetExpenseService budgetExpenseService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    @Autowired
    public BudgetController(BudgetService budgetService,
                            BudgetExpenseService budgetExpenseService,
                            BillWorkspaceService workspaces,
                            CurrentUserAdvice userAdvice) {
        this.budgetService = budgetService;
        this.budgetExpenseService = budgetExpenseService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public BudgetController(BudgetService budgetService, BudgetExpenseService budgetExpenseService) {
        this(budgetService, budgetExpenseService, null, null);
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

    private GroupBudget requireBudgetInWorkspace(Long budgetId, BillWorkspace ws) {
        GroupBudget budget = budgetService.getBudgetById(budgetId);
        if (!ws.groupId().equalsIgnoreCase(budget.getGroupId())) {
            throw new SecurityException("Access denied: budget #" + budgetId + " belongs to another group.");
        }
        return budget;
    }

    @GetMapping
    public String viewBudgetsPage(@RequestParam(required = false) String currentUser,
                                  @RequestParam(required = false) Long budgetId,
                                  HttpSession session,
                                  Model model) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }

        List<GroupBudget> budgets = new ArrayList<>();
        List<String> members = DEMO_MEMBERS;
        GroupBudget selectedBudget = null;
        List<CategoryResponseDTO> categoryViews = new ArrayList<>();
        List<BudgetExpense> expenses = new ArrayList<>();
        BigDecimal totalAllocated = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal unallocated = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal totalSpent = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal remainingLimit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        boolean isBudgetOverrun = false;
        BigDecimal budgetOverrunAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            members = ws.members();
            budgets = budgetService.getBudgetsByGroupIdOrdered(ws.groupId());

            if (budgetId != null) {
                selectedBudget = budgets.stream()
                        .filter(b -> b.getId() != null && b.getId().equals(budgetId))
                        .findFirst()
                        .orElse(null);
                if (selectedBudget == null) {
                    model.addAttribute("errorMessage", "Access denied or budget not found in your active group.");
                }
            }
            if (selectedBudget == null && !budgets.isEmpty()) {
                selectedBudget = budgets.stream()
                        .filter(b -> b.getStatus() == BudgetStatus.ACTIVE || b.getStatus() == BudgetStatus.EXCEEDED)
                        .findFirst()
                        .orElse(budgets.get(0));
            }

            if (selectedBudget != null && selectedBudget.getId() != null) {
                Long bId = selectedBudget.getId();
                totalAllocated = budgetService.calculateTotalAllocatedAmount(bId);
                unallocated = budgetService.calculateUnallocatedAmount(bId);
                totalSpent = budgetExpenseService.calculateTotalBudgetSpending(bId);
                remainingLimit = budgetExpenseService.calculateRemainingBudgetAmount(bId);
                isBudgetOverrun = budgetExpenseService.isBudgetOverrun(bId);
                budgetOverrunAmount = budgetExpenseService.getBudgetOverrunAmount(bId);
                categoryViews = budgetExpenseService.getCategorySpendingViews(bId);
                expenses = budgetExpenseService.getExpensesByBudgetId(bId);
            }
        } catch (Exception ex) {
            model.addAttribute("errorMessage", "Could not load budget data: " + ex.getMessage());
        }

        model.addAttribute("budgets", budgets);
        model.addAttribute("selectedBudget", selectedBudget);
        model.addAttribute("categories", categoryViews);
        model.addAttribute("expenses", expenses);
        model.addAttribute("totalAllocated", totalAllocated);
        model.addAttribute("unallocated", unallocated);
        model.addAttribute("totalSpent", totalSpent);
        model.addAttribute("remainingLimit", remainingLimit);
        model.addAttribute("isBudgetOverrun", isBudgetOverrun);
        model.addAttribute("budgetOverrunAmount", budgetOverrunAmount);
        model.addAttribute("members", members);
        model.addAttribute("currentUser", effectiveUser);
        model.addAttribute("today", LocalDate.now());

        return "budgets";
    }

    @PostMapping("/create")
    public String createBudget(@RequestParam(required = false) String currentUser,
                               @RequestParam String name,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodStart,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate periodEnd,
                               @RequestParam BigDecimal totalLimit,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/budgets";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            GroupBudget budget = budgetService.createBudget(ws.groupId(), effectiveUser, name,
                    periodStart, periodEnd, totalLimit);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Budget '" + budget.getName() + "' created successfully with limit ৳" + budget.getTotalLimit() + ".");
            return "redirect:/budgets?budgetId=" + budget.getId();
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/budgets";
        }
    }

    @PostMapping("/categories/add")
    public String addCategory(@RequestParam(required = false) String currentUser,
                              @RequestParam Long budgetId,
                              @RequestParam String name,
                              @RequestParam BigDecimal allocatedAmount,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/budgets";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireBudgetInWorkspace(budgetId, ws);
            BudgetCategory category = budgetService.allocateCategory(budgetId, name, allocatedAmount);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Category '" + category.getName() + "' allocated with ৳" + category.getAllocatedAmount() + ".");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/budgets?budgetId=" + budgetId;
    }

    @PostMapping("/expenses/record")
    public String recordExpense(@RequestParam(required = false) String currentUser,
                                @RequestParam Long budgetId,
                                @RequestParam Long categoryId,
                                @RequestParam String payerId,
                                @RequestParam BigDecimal amount,
                                @RequestParam String description,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate expenseDate,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/budgets";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireBudgetInWorkspace(budgetId, ws);
            if (!ws.hasMember(payerId)) {
                throw new IllegalArgumentException("Payer must be a member of the active group.");
            }
            BudgetExpense expense = budgetExpenseService.recordExpense(budgetId, categoryId, payerId,
                    payerId, amount, description, expenseDate);
            String message = "Expense recorded: " + payerId + " spent ৳" + amount + " on " + description + ".";
            if (budgetExpenseService.isCategoryOverrun(categoryId)) {
                message += " Warning: Category '" + expense.getCategory().getName() + "' has exceeded its limit!";
            }
            redirectAttributes.addFlashAttribute("successMessage", message);
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/budgets?budgetId=" + budgetId;
    }

    @PostMapping("/expenses/{expenseId}/void")
    public String voidExpense(@RequestParam(required = false) String currentUser,
                              @RequestParam Long budgetId,
                              @PathVariable Long expenseId,
                              @RequestParam String reason,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/budgets";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireBudgetInWorkspace(budgetId, ws);
            BudgetExpense existing = budgetExpenseService.getExpenseById(expenseId);
            if (existing.getCategory() == null || existing.getCategory().getBudget() == null
                    || !budgetId.equals(existing.getCategory().getBudget().getId())) {
                throw new SecurityException("Access denied: expense #" + expenseId + " does not belong to budget #" + budgetId + ".");
            }
            budgetExpenseService.voidExpense(expenseId, reason);
            redirectAttributes.addFlashAttribute("successMessage", "Expense transaction voided successfully.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/budgets?budgetId=" + budgetId;
    }

    @PostMapping("/{budgetId}/archive")
    public String archiveBudget(@RequestParam(required = false) String currentUser,
                                @PathVariable Long budgetId,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveAuthenticatedUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/budgets";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            requireBudgetInWorkspace(budgetId, ws);
            budgetService.archiveBudget(budgetId);
            redirectAttributes.addFlashAttribute("successMessage", "Budget archived successfully.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/budgets?budgetId=" + budgetId;
    }
}
