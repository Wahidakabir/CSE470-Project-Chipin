package com.chipin.chipin.controller;

import org.springframework.web.bind.annotation.CrossOrigin;

import com.chipin.chipin.dto.ContributionPlanResponseDTO;
import com.chipin.chipin.dto.ContributionResponseDTO;
import com.chipin.chipin.dto.CreateGoalRequest;
import com.chipin.chipin.dto.GoalResponseDTO;
import com.chipin.chipin.dto.MilestoneResponseDTO;
import com.chipin.chipin.dto.RecordContributionRequest;
import com.chipin.chipin.dto.SetPlanRequest;
import com.chipin.chipin.model.Contribution;
import com.chipin.chipin.model.ContributionPlan;
import com.chipin.chipin.model.SavingsGoal;
import com.chipin.chipin.exception.PlanNotFoundException;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.ContributionPlanService;
import com.chipin.chipin.service.ContributionService;
import com.chipin.chipin.service.GoalService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST Controller exposing API endpoints for Feature 15: Collaborative Savings Goals and Milestone Tracking.
 * Enforces authenticated user identity and active workspace authorization.
 */
@RestController
@RequestMapping("/api/savings-goals")
@CrossOrigin
public class SavingsGoalApiController {

    private final GoalService goalService;
    private final ContributionPlanService contributionPlanService;
    private final ContributionService contributionService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public SavingsGoalApiController(GoalService goalService,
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

    public SavingsGoalApiController(GoalService goalService,
                                    ContributionPlanService contributionPlanService,
                                    ContributionService contributionService) {
        this(goalService, contributionPlanService, contributionService, null, null);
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

    private BillWorkspace requireGoalInWorkspace(Long goalId, HttpSession session) {
        if (userAdvice == null || workspaces == null) {
            return null;
        }
        String user = requireSessionUser(session, null);
        BillWorkspace ws = resolveWorkspace(session, user);
        SavingsGoal goal = goalService.getGoalEntityById(goalId);
        if (!ws.groupId().equalsIgnoreCase(goal.getGroupId())) {
            throw new SecurityException("Access denied: savings goal #" + goalId + " belongs to another group.");
        }
        return ws;
    }

    // ==========================================
    // 1. Goal Endpoints
    // ==========================================

    @PostMapping
    public ResponseEntity<GoalResponseDTO> createGoal(@Valid @RequestBody CreateGoalRequest request,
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
        SavingsGoal createdGoal = goalService.createGoal(
                groupId,
                userAdvice != null ? user : request.getCreatorId(),
                request.getTitle(),
                request.getDescription(),
                request.getTargetAmount(),
                request.getDeadline()
        );
        GoalResponseDTO response = goalService.getGoalById(createdGoal.getId());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public ResponseEntity<List<GoalResponseDTO>> getGoalsByGroupId(
            @RequestParam(value = "groupId", required = false) String groupId,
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
        List<GoalResponseDTO> goals = goalService.getGoalsByGroupId(effectiveGroupId);
        return ResponseEntity.ok(goals);
    }

    @GetMapping("/{id}")
    public ResponseEntity<GoalResponseDTO> getGoalById(@PathVariable("id") Long id, HttpSession session) {
        requireGoalInWorkspace(id, session);
        GoalResponseDTO goal = goalService.getGoalById(id);
        return ResponseEntity.ok(goal);
    }

    @GetMapping("/{id}/milestones")
    public ResponseEntity<List<MilestoneResponseDTO>> getMilestonesByGoalId(@PathVariable("id") Long id,
                                                                            HttpSession session) {
        requireGoalInWorkspace(id, session);
        List<MilestoneResponseDTO> milestones = goalService.getMilestonesByGoalId(id);
        return ResponseEntity.ok(milestones);
    }

    // ==========================================
    // 2. Contribution Plan (Pledge) Endpoints
    // ==========================================

    @PostMapping("/{id}/plans")
    public ResponseEntity<ContributionPlanResponseDTO> setOrUpdatePlan(
            @PathVariable("id") Long id,
            @Valid @RequestBody SetPlanRequest request,
            HttpSession session) {
        BillWorkspace ws = requireGoalInWorkspace(id, session);
        if (ws != null && !ws.hasMember(request.getMemberId()) && !ws.hasMember(request.getMemberName())) {
            throw new IllegalArgumentException("Member must belong to the active group.");
        }
        ContributionPlan plan = contributionPlanService.setOrUpdatePlan(
                id,
                request.getMemberId(),
                request.getMemberName(),
                request.getPlannedAmount()
        );
        return ResponseEntity.ok(ContributionPlanResponseDTO.fromEntity(plan));
    }

    @GetMapping("/{id}/plans")
    public ResponseEntity<List<ContributionPlanResponseDTO>> getPlansByGoalId(@PathVariable("id") Long id,
                                                                              HttpSession session) {
        requireGoalInWorkspace(id, session);
        List<ContributionPlanResponseDTO> plans = contributionPlanService.getPlanDTOsByGoalId(id);
        return ResponseEntity.ok(plans);
    }

    @GetMapping("/{id}/plans/{memberId}")
    public ResponseEntity<ContributionPlanResponseDTO> getPlanByMemberId(
            @PathVariable("id") Long id,
            @PathVariable("memberId") String memberId,
            HttpSession session) {
        requireGoalInWorkspace(id, session);
        ContributionPlanResponseDTO plan = contributionPlanService.getPlanDTOByGoalIdAndMemberId(id, memberId)
                .orElseThrow(() -> new PlanNotFoundException(
                        String.format("Contribution plan not found for member '%s' on goal ID %d", memberId, id)
                ));
        return ResponseEntity.ok(plan);
    }

    // ==========================================
    // 3. Contribution Endpoints
    // ==========================================

    @PostMapping("/{id}/contributions")
    public ResponseEntity<ContributionResponseDTO> recordContribution(
            @PathVariable("id") Long id,
            @Valid @RequestBody RecordContributionRequest request,
            HttpSession session) {
        BillWorkspace ws = requireGoalInWorkspace(id, session);
        if (ws != null && !ws.hasMember(request.getMemberId()) && !ws.hasMember(request.getMemberName())) {
            throw new IllegalArgumentException("Contributor must be a member of the active group.");
        }
        Contribution contribution = contributionService.recordContribution(
                id,
                request.getMemberId(),
                request.getMemberName(),
                request.getAmount(),
                request.getNote()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ContributionResponseDTO.fromEntity(contribution));
    }

    @GetMapping("/{id}/contributions")
    public ResponseEntity<List<ContributionResponseDTO>> getContributions(
            @PathVariable("id") Long id,
            @RequestParam(value = "memberId", required = false) String memberId,
            HttpSession session) {
        requireGoalInWorkspace(id, session);
        List<ContributionResponseDTO> contributions;
        if (memberId != null && !memberId.isBlank()) {
            contributions = contributionService.getContributionDTOsByMember(id, memberId);
        } else {
            contributions = contributionService.getContributionDTOsByGoalId(id);
        }
        return ResponseEntity.ok(contributions);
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
}
