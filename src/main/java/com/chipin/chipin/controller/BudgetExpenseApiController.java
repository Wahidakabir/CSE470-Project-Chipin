package com.chipin.chipin.controller;

import org.springframework.web.bind.annotation.CrossOrigin;

import com.chipin.chipin.dto.ExpenseResponseDTO;
import com.chipin.chipin.dto.RecordExpenseRequest;
import com.chipin.chipin.dto.UpdateExpenseRequest;
import com.chipin.chipin.dto.VoidExpenseRequest;
import com.chipin.chipin.model.BudgetCategory;
import com.chipin.chipin.model.BudgetExpense;
import com.chipin.chipin.model.ExpenseStatus;
import com.chipin.chipin.model.GroupBudget;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.BudgetExpenseService;
import com.chipin.chipin.service.BudgetService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * REST controller managing expense transactions recorded under group budgets in Feature 11.
 * Enforces workspace ownership, nested resource ownership, chronological-descending ordering, and partial update semantics.
 */
@RestController
@RequestMapping("/api/budgets/{budgetId}/expenses")
@CrossOrigin
public class BudgetExpenseApiController {

    private final BudgetExpenseService budgetExpenseService;
    private final BudgetService budgetService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public BudgetExpenseApiController(BudgetExpenseService budgetExpenseService,
                                      BudgetService budgetService,
                                      BillWorkspaceService workspaces,
                                      CurrentUserAdvice userAdvice) {
        this.budgetExpenseService = budgetExpenseService;
        this.budgetService = budgetService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public BudgetExpenseApiController(BudgetExpenseService budgetExpenseService, BudgetService budgetService) {
        this(budgetExpenseService, budgetService, null, null);
    }

    private BillWorkspace requireBudgetInWorkspace(Long budgetId, HttpSession session) {
        if (userAdvice == null || workspaces == null) {
            return null;
        }
        String user = session != null ? userAdvice.resolveCurrentUser(session) : null;
        if (user == null || user.isBlank() || "Guest".equalsIgnoreCase(user)) {
            throw new SecurityException("Access denied: authenticated user session is required.");
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), user.trim());
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(user.trim())) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        GroupBudget budget = budgetService.getBudgetById(budgetId);
        if (!ws.groupId().equalsIgnoreCase(budget.getGroupId())) {
            throw new SecurityException("Access denied: budget #" + budgetId + " belongs to another group.");
        }
        return ws;
    }

    @PostMapping
    public ResponseEntity<ExpenseResponseDTO> recordExpense(
            @PathVariable("budgetId") Long budgetId,
            @Valid @RequestBody RecordExpenseRequest request,
            HttpSession session) {
        BillWorkspace ws = requireBudgetInWorkspace(budgetId, session);
        if (ws != null && !ws.hasMember(request.getPayerId()) && !ws.hasMember(request.getPayerName())) {
            throw new IllegalArgumentException("Payer must be a member of the active group.");
        }
        BudgetExpense expense = budgetExpenseService.recordExpense(
                budgetId,
                request.getCategoryId(),
                request.getPayerId(),
                request.getPayerName(),
                request.getAmount(),
                request.getDescription(),
                request.getExpenseDate(),
                request.getExternalExpenseId()
        );

        Map<Long, String> categoryNames = getCategoryNameMap(budgetId);
        return ResponseEntity.status(HttpStatus.CREATED).body(toExpenseResponseDTO(expense, budgetId, categoryNames));
    }

    @GetMapping
    public ResponseEntity<List<ExpenseResponseDTO>> getExpenses(
            @PathVariable("budgetId") Long budgetId,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "status", required = false) ExpenseStatus status,
            HttpSession session) {
        requireBudgetInWorkspace(budgetId, session);
        Map<Long, String> categoryNames = getCategoryNameMap(budgetId);

        List<BudgetExpense> expenses;
        if (categoryId != null) {
            if (!categoryNames.containsKey(categoryId)) {
                throw new IllegalArgumentException(
                        "Category ID " + categoryId + " does not belong to budget ID " + budgetId
                );
            }

            expenses = (status != null)
                    ? budgetExpenseService.getExpensesByCategoryIdAndStatus(categoryId, status)
                    : budgetExpenseService.getExpensesByCategoryId(categoryId);
        } else {
            expenses = (status != null)
                    ? budgetExpenseService.getExpensesByBudgetIdAndStatus(budgetId, status)
                    : budgetExpenseService.getExpensesByBudgetId(budgetId);
        }

        List<ExpenseResponseDTO> response = expenses.stream()
                .sorted(Comparator.comparing(BudgetExpense::getExpenseDate, Comparator.reverseOrder())
                        .thenComparing(BudgetExpense::getId, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(e -> toExpenseResponseDTO(e, budgetId, categoryNames))
                .toList();

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{expenseId}")
    public ResponseEntity<ExpenseResponseDTO> getExpenseById(
            @PathVariable("budgetId") Long budgetId,
            @PathVariable("expenseId") Long expenseId,
            HttpSession session) {
        requireBudgetInWorkspace(budgetId, session);
        Map<Long, String> categoryNames = getCategoryNameMap(budgetId);
        BudgetExpense expense = getAndValidateExpenseBelongsToBudget(budgetId, expenseId, categoryNames);
        return ResponseEntity.ok(toExpenseResponseDTO(expense, budgetId, categoryNames));
    }

    @PatchMapping("/{expenseId}")
    public ResponseEntity<ExpenseResponseDTO> updateExpense(
            @PathVariable("budgetId") Long budgetId,
            @PathVariable("expenseId") Long expenseId,
            @Valid @RequestBody UpdateExpenseRequest request,
            HttpSession session) {
        BillWorkspace ws = requireBudgetInWorkspace(budgetId, session);
        if (ws != null && request.getPayerName() != null && !request.getPayerName().isBlank()
                && !ws.hasMember(request.getPayerName())) {
            throw new IllegalArgumentException("Payer must be a member of the active group.");
        }
        Map<Long, String> categoryNames = getCategoryNameMap(budgetId);
        getAndValidateExpenseBelongsToBudget(budgetId, expenseId, categoryNames);

        BudgetExpense updated = budgetExpenseService.updateExpense(
                expenseId,
                request.getAmount(),
                request.getDescription(),
                request.getExpenseDate(),
                request.getPayerName(),
                request.getCategoryId()
        );
        return ResponseEntity.ok(toExpenseResponseDTO(updated, budgetId, categoryNames));
    }

    @PostMapping("/{expenseId}/void")
    public ResponseEntity<ExpenseResponseDTO> voidExpense(
            @PathVariable("budgetId") Long budgetId,
            @PathVariable("expenseId") Long expenseId,
            @Valid @RequestBody VoidExpenseRequest request,
            HttpSession session) {
        requireBudgetInWorkspace(budgetId, session);
        Map<Long, String> categoryNames = getCategoryNameMap(budgetId);
        getAndValidateExpenseBelongsToBudget(budgetId, expenseId, categoryNames);

        BudgetExpense voided = budgetExpenseService.voidExpense(expenseId, request.getReason());
        return ResponseEntity.ok(toExpenseResponseDTO(voided, budgetId, categoryNames));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<Map<String, Object>> handleSecurity(SecurityException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                "status", 403,
                "error", "Forbidden",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of(
                "status", 400,
                "error", "Bad Request",
                "message", ex.getMessage()
        ));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(IllegalStateException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                "status", 409,
                "error", "Conflict",
                "message", ex.getMessage()
        ));
    }

    // ==========================================
    // Private Helpers
    // ==========================================

    private Map<Long, String> getCategoryNameMap(Long budgetId) {
        return budgetService.getCategoriesByBudgetId(budgetId).stream()
                .collect(Collectors.toMap(BudgetCategory::getId, BudgetCategory::getName));
    }

    private BudgetExpense getAndValidateExpenseBelongsToBudget(
            Long budgetId, Long expenseId, Map<Long, String> categoryNames) {
        BudgetExpense expense = budgetExpenseService.getExpenseById(expenseId);

        Long categoryId = expense.getCategory().getId();
        if (!categoryNames.containsKey(categoryId)) {
            throw new IllegalArgumentException(
                    "Expense ID " + expenseId + " does not belong to budget ID " + budgetId
            );
        }

        return expense;
    }

    private ExpenseResponseDTO toExpenseResponseDTO(
            BudgetExpense expense, Long budgetId, Map<Long, String> categoryNames) {
        Long categoryId = expense.getCategory().getId();
        String categoryName = categoryNames.get(categoryId);
        return ExpenseResponseDTO.fromEntity(expense, budgetId, categoryId, categoryName);
    }
}
