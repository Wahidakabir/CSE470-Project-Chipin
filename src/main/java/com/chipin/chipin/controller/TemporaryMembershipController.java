package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.model.TemporaryMembership;
import com.chipin.chipin.service.TemporaryMembershipService;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Controller
@RequestMapping("/temp-members")
public class TemporaryMembershipController {

    private final TemporaryMembershipService service;
    private final CurrentUserAdvice userAdvice;

    private final BillWorkspaceService workspaces;

    public TemporaryMembershipController(TemporaryMembershipService service, CurrentUserAdvice userAdvice,
                 BillWorkspaceService workspaces) {
        this.workspaces = workspaces;
        this.service = service;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    // Throws unless the signed-in user belongs to the active group.
    private String actor(HttpSession session) {
        return workspace(session).requireMember(userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewPage(HttpSession session, Model model) {
        String currentUser = userAdvice.resolveCurrentUser(session);
        BillWorkspace ws = workspace(session);
        String workspaceId = ws.groupId();
        List<TemporaryMembership> memberships = service.getMemberships(workspaceId);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", ws.members());
        model.addAttribute("memberships", memberships);
        model.addAttribute("today", LocalDate.now());
        return "temp-members";
    }

    @PostMapping("/add")
    public String addMember(HttpSession session,
                            @RequestParam String memberName,
                            @RequestParam String eventLabel,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                            @RequestParam(defaultValue = "0.00") BigDecimal finalBalance,
                            RedirectAttributes ra) {
        try {
            actor(session);
            service.addTemporaryMember(workspace(session).groupId(), memberName, eventLabel, startDate, endDate, finalBalance);
            ra.addFlashAttribute("successMessage", "Temporary member '" + memberName + "' added.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/temp-members";
    }

    @PostMapping("/{id}/settle-archive")
    public String settleAndArchive(@PathVariable Long id,
                                   @RequestParam(required = false) BigDecimal finalBalance,
                                   @RequestParam(defaultValue = "true") boolean archiveNow,
                                   HttpSession session,
                                   RedirectAttributes ra) {
        try {
            actor(session);
            service.updateBalanceAndArchive(id, workspace(session).groupId(), finalBalance, archiveNow);
            ra.addFlashAttribute("successMessage", archiveNow ? "Membership settled and archived." : "Final balance updated.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/temp-members";
    }
}