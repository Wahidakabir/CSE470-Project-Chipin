package com.chipin.chipin.controller;

import org.springframework.web.bind.annotation.CrossOrigin;

import com.chipin.chipin.dto.BudgetResponseDTO;
import com.chipin.chipin.dto.BudgetSpendingResponseDTO;
import com.chipin.chipin.dto.BudgetSummaryResponseDTO;
import com.chipin.chipin.dto.CategoryResponseDTO;
import com.chipin.chipin.dto.CreateBudgetRequest;
import com.chipin.chipin.dto.CreateCategoryRequest;
import com.chipin.chipin.dto.UpdateBudgetRequest;
import com.chipin.chipin.dto.UpdateCategoryRequest;
import com.chipin.chipin.model.BudgetCategory;
import com.chipin.chipin.model.BudgetStatus;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * REST controller managing group budget configurations, category allocations,
 * lifecycle transitions, and real-time spending summaries for Feature 11.
 * Enforces authenticated user identity and active workspace authorization.
 */
@RestController
@RequestMapping("/api/budgets")
@CrossOrigin
public class BudgetApiController {

    private final BudgetService budgetService;
    private final BudgetExpenseService budgetExpenseService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public BudgetApiController(BudgetService budgetService,
                               BudgetExpenseService budgetExpenseService,
                               BillWorkspaceService workspaces,
                               CurrentUserAdvice userAdvice) {
        this.budgetService = budgetService;
        this.budgetExpenseService = budgetExpenseService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public BudgetApiController(BudgetService budgetService, BudgetExpenseService budgetExpenseService) {
        this(budgetService, budgetExpenseService, null, null);
    }

    private String requireSessionUser(HttpSession session, String suppliedUser) {
        if (userAdvice == null) {
            return suppliedUser;
        }
        String resolved = session != null ? userAdvice.resolveCurrentUser(session) : null;
        if (resolved == null || resolved.isBlank() || "Guest".equalsIgnoreCase(resolved)) {
            throw new SecurityException("Access denied: authenticated user session is required.");
        }
        if (suppliedUser != null && !suppliedUser.isBlank() && !resolved.equalsIgnoreCase(suppliedUser.trim())) {
            throw new SecurityException("Access denied: cannot act as another user.");
        }
        return resolved.trim();
    }

    private BillWorkspace resolveWorkspace(HttpSession session, String effectiveUser) {
        if (workspaces == null || userAdvice == null) {
            return null;
        }
        BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session), effectiveUser);
        if (ws.groupId().startsWith("grp_") && !ws.hasMember(effectiveUser)) {
            throw new SecurityException("Access denied: you are not a member of the active group.");
        }
        return ws;
    }

    private GroupBudget requireBudgetInWorkspace(Long id, HttpSession session) {
        GroupBudget budget = budgetService.getBudgetById(id);
        if (userAdvice != null && workspaces != null) {
            String user = requireSessionUser(session, null);
            BillWorkspace ws = resolveWorkspace(session, user);
            if (!ws.groupId().equalsIgnoreCase(budget.getGroupId())) {
                throw new SecurityException("Access denied: budget #" + id + " belongs to another group.");
            }
        }
        return budget;
    }

    // ==========================================
    // 1. Budget Endpoints
    // ==========================================

    @PostMapping
    public ResponseEntity<BudgetResponseDTO> createBudget(@Valid @RequestBody CreateBudgetRequest request,
                                                          HttpSession session) {
        String user = requireSessionUser(session, request.getCreatorId());
        BillWorkspace ws = resolveWorkspace(session, user);
        String groupId = request.getGroupId();
        if (ws != null) {
            if (groupId != null && !groupId.isBlank() && !ws.groupId().equalsIgnoreCase(groupId.trim())) {
                throw new SecurityException("Access denied: requested group does not match your active workspace.");
            }
            groupId = ws.groupId();
        }
        GroupBudget budget = budgetService.createBudget(
                groupId,
                userAdvice != null ? user : request.getCreatorId(),
                request.getName(),
                request.getPeriodStart(),
                request.getPeriodEnd(),
                request.getTotalLimit()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(toBudgetResponseDTO(budget));
    }

    @GetMapping("/{id}")
    public ResponseEntity<BudgetResponseDTO> getBudgetById(@PathVariable("id") Long id, HttpSession session) {
        GroupBudget budget = requireBudgetInWorkspace(id, session);
        return ResponseEntity.ok(toBudgetResponseDTO(budget));
    }

    @GetMapping
    public ResponseEntity<List<BudgetSummaryResponseDTO>> getBudgetsByGroupId(
            @RequestParam(value = "groupId", required = false) String groupId,
            @RequestParam(value = "status", required = false) BudgetStatus status,
            HttpSession session) {
        String effectiveGroupId = groupId;
        if (userAdvice != null && workspaces != null) {
            String user = requireSessionUser(session, null);
            BillWorkspace ws = resolveWorkspace(session, user);
            if (groupId != null && !groupId.isBlank() && !ws.groupId().equalsIgnoreCase(groupId.trim())) {
                throw new SecurityException("Access denied: requested group does not match your active workspace.");
            }
            effectiveGroupId = ws.groupId();
        }
        if (effectiveGroupId == null || effectiveGroupId.trim().isEmpty()) {
            throw new IllegalArgumentException("Group ID is required and cannot be blank");
        }

        List<GroupBudget> budgets = (status != null)
                ? budgetService.getBudgetsByGroupIdAndStatus(effectiveGroupId.trim(), status)
                : budgetService.getBudgetsByGroupId(effectiveGroupId.trim());

        List<BudgetSummaryResponseDTO> summaries = budgets.stream()
                .map(this::toBudgetSummaryResponseDTO)
                .toList();

        return ResponseEntity.ok(summaries);
    }

    @PutMapping("/{id}")
    public ResponseEntity<BudgetResponseDTO> updateBudget(
            @PathVariable("id") Long id,
            @Valid @RequestBody UpdateBudgetRequest request,
            HttpSession session) {
        requireBudgetInWorkspace(id, session);
        GroupBudget updated = budgetService.updateBudget(
                id,
                request.getName(),
                request.getPeriodStart(),
                request.getPeriodEnd(),
                request.getTotalLimit()
        );
        return ResponseEntity.ok(toBudgetResponseDTO(updated));
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<BudgetResponseDTO> archiveBudget(@PathVariable("id") Long id, HttpSession session) {
        requireBudgetInWorkspace(id, session);
        GroupBudget archived = budgetService.archiveBudget(id);
        return ResponseEntity.ok(toBudgetResponseDTO(archived));
    }

    @GetMapping("/{id}/spending")
    public ResponseEntity<BudgetSpendingResponseDTO> getBudgetSpending(@PathVariable("id") Long id,
                                                                       HttpSession session) {
        GroupBudget budget = requireBudgetInWorkspace(id, session);
        BigDecimal totalLimit = budget.getTotalLimit();
        BigDecimal totalAllocated = budgetService.calculateTotalAllocatedAmount(id);
        BigDecimal unallocated = budgetService.calculateUnallocatedAmount(id);
        BigDecimal totalSpent = budgetExpenseService.calculateTotalBudgetSpending(id);
        BigDecimal remainingLimit = budgetExpenseService.calculateRemainingBudgetAmount(id);
        boolean isBudgetOverrun = budgetExpenseService.isBudgetOverrun(id);
        BigDecimal budgetOverrunAmount = budgetExpenseService.getBudgetOverrunAmount(id);
        boolean hasAnyCategoryOverrun = budgetExpenseService.hasAnyCategoryOverrun(id);

        List<CategoryResponseDTO> categoryDTOs = budgetExpenseService.getCategorySpendingViews(id);

        BudgetSpendingResponseDTO spendingDTO = new BudgetSpendingResponseDTO(
                id,
                totalLimit,
                totalAllocated,
                unallocated,
                totalSpent,
                remainingLimit,
                isBudgetOverrun,
                budgetOverrunAmount,
                hasAnyCategoryOverrun,
                categoryDTOs
        );

        return ResponseEntity.ok(spendingDTO);
    }

    // ==========================================
    // 2. Category Endpoints
    // ==========================================

    @PostMapping("/{budgetId}/categories")
    public ResponseEntity<CategoryResponseDTO> createCategory(
            @PathVariable("budgetId") Long budgetId,
            @Valid @RequestBody CreateCategoryRequest request,
            HttpSession session) {
        requireBudgetInWorkspace(budgetId, session);
        BudgetCategory category = budgetService.allocateCategory(
                budgetId,
                request.getName(),
                request.getAllocatedAmount()
        );
        CategoryResponseDTO response = CategoryResponseDTO.fromEntity(
                category,
                BigDecimal.ZERO,
                budgetId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{budgetId}/categories")
    public ResponseEntity<List<CategoryResponseDTO>> getCategoriesByBudgetId(
            @PathVariable("budgetId") Long budgetId,
            HttpSession session) {
        requireBudgetInWorkspace(budgetId, session);
        List<CategoryResponseDTO> response = budgetExpenseService.getCategorySpendingViews(budgetId);
        return ResponseEntity.ok(response);
    }

    @PutMapping("/{budgetId}/categories/{categoryId}")
    public ResponseEntity<CategoryResponseDTO> updateCategoryAllocation(
            @PathVariable("budgetId") Long budgetId,
            @PathVariable("categoryId") Long categoryId,
            @Valid @RequestBody UpdateCategoryRequest request,
            HttpSession session) {
        requireBudgetInWorkspace(budgetId, session);
        BudgetCategory updated = budgetService.updateCategoryAllocation(
                budgetId,
                categoryId,
                request.getAllocatedAmount()
        );
        return ResponseEntity.ok(toCategoryResponseDTO(updated, budgetId));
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
    // 3. Mapping Helpers
    // ==========================================

    private BudgetResponseDTO toBudgetResponseDTO(GroupBudget budget) {
        Long budgetId = budget.getId();
        BigDecimal totalAllocated = budgetService.calculateTotalAllocatedAmount(budgetId);
        BigDecimal unallocated = budgetService.calculateUnallocatedAmount(budgetId);
        BigDecimal totalSpent = budgetExpenseService.calculateTotalBudgetSpending(budgetId);
        boolean isOverrun = budgetExpenseService.isBudgetOverrun(budgetId);
        BigDecimal overrunAmount = budgetExpenseService.getBudgetOverrunAmount(budgetId);

        List<CategoryResponseDTO> categoryDTOs = budgetExpenseService.getCategorySpendingViews(budgetId);

        return BudgetResponseDTO.fromEntity(
                budget,
                totalAllocated,
                unallocated,
                totalSpent,
                isOverrun,
                overrunAmount,
                categoryDTOs
        );
    }

    private BudgetSummaryResponseDTO toBudgetSummaryResponseDTO(GroupBudget budget) {
        Long budgetId = budget.getId();
        BigDecimal totalAllocated = budgetService.calculateTotalAllocatedAmount(budgetId);
        BigDecimal unallocated = budgetService.calculateUnallocatedAmount(budgetId);
        BigDecimal totalSpent = budgetExpenseService.calculateTotalBudgetSpending(budgetId);
        boolean isOverrun = budgetExpenseService.isBudgetOverrun(budgetId);
        BigDecimal overrunAmount = budgetExpenseService.getBudgetOverrunAmount(budgetId);
        int categoryCount = budgetService.getCategoriesByBudgetId(budgetId).size();

        return BudgetSummaryResponseDTO.fromEntity(
                budget,
                totalAllocated,
                unallocated,
                totalSpent,
                isOverrun,
                overrunAmount,
                categoryCount
        );
    }

    private CategoryResponseDTO toCategoryResponseDTO(BudgetCategory category, Long budgetId) {
        BigDecimal spent = budgetExpenseService.calculateCategorySpending(category.getId());
        return CategoryResponseDTO.fromEntity(category, spent, budgetId);
    }
}
