package com.chipin.chipin.controller;

import com.chipin.chipin.config.AdminAuthInterceptor;
import com.chipin.chipin.model.AppUser;
import com.chipin.chipin.repository.AppUserRepository;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.AccountStatusService;
import com.chipin.chipin.service.AnomalyService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.List;

// Feature 18: admin review page. Decisions are made by services. The actor is always the logged-in user.
@Controller
@RequestMapping("/anomalies")
public class AnomalyController {

    private final AnomalyService anomalies;
    private final AccountStatusService accounts;
    private final AppUserRepository users;
    private final CurrentUserAdvice userAdvice;
    private final BillWorkspaceService workspaces;

    public AnomalyController(AnomalyService anomalies, AccountStatusService accounts, AppUserRepository users,
                             CurrentUserAdvice userAdvice, BillWorkspaceService workspaces) {
        this.anomalies = anomalies;
        this.accounts = accounts;
        this.users = users;
        this.userAdvice = userAdvice;
        this.workspaces = workspaces;
    }

    @GetMapping
    public String page(HttpSession session, Model model) {
        boolean isAdmin = admin(session) != null;
        String me = isAdmin ? admin(session) : userAdvice.resolveCurrentUser(session);
        List<String> members = users.findAll().stream().map(AppUser::getDisplayName).toList();
        // Users see flags from their active account or about themselves; admins see all of them.
        var flags = anomalies.openFlags();
        if (!isAdmin) {
            String groupId = workspaces.resolve(userAdvice.resolveGroupId(session), me).groupId();
            flags = flags.stream()
                    .filter(flag -> groupId.equals(flag.getGroupId()) || me.equalsIgnoreCase(flag.getSubjectUserId()))
                    .toList();
        }
        model.addAttribute("openFlags", flags);
        model.addAttribute("dismissedCounts", anomalies.dismissedCountsByRule());
        model.addAttribute("statuses", accounts.statusTable(members));
        model.addAttribute("pendingBans", accounts.pendingBanRequests());
        model.addAttribute("isAdmin", isAdmin);
        model.addAttribute("currentUser", me);
        model.addAttribute("members", members);
        return "anomalies";
    }

    @PostMapping("/{id}/confirm")
    public String confirm(@PathVariable Long id, @RequestParam String note,
                          HttpSession session, RedirectAttributes redirect) {
        try {
            anomalies.confirm(id, admin(session), note);
            redirect.addFlashAttribute("successMessage", "Flag confirmed. The member's trust score was updated.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies";
    }

    @PostMapping("/{id}/dismiss")
    public String dismiss(@PathVariable Long id, @RequestParam String note,
                          HttpSession session, RedirectAttributes redirect) {
        try {
            anomalies.dismiss(id, admin(session), note);
            redirect.addFlashAttribute("successMessage", "Flag dismissed. It will not be raised again.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies";
    }

    @PostMapping("/users/suspend")
    public String suspend(@RequestParam String userId, @RequestParam String reason,
                          HttpSession session, RedirectAttributes redirect) {
        try {
            accounts.suspend(admin(session), userId, reason);
            redirect.addFlashAttribute("successMessage", userId + " is suspended. This can be reversed.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies";
    }

    @PostMapping("/users/reinstate")
    public String reinstate(@RequestParam String userId, @RequestParam String note,
                            HttpSession session, RedirectAttributes redirect) {
        try {
            accounts.reinstate(admin(session), userId, note);
            redirect.addFlashAttribute("successMessage", userId + " is reinstated.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies";
    }

    @PostMapping("/users/ban-request")
    public String requestBan(@RequestParam String userId, @RequestParam Long flagId, @RequestParam String reason,
                             HttpSession session, RedirectAttributes redirect) {
        try {
            accounts.requestBan(admin(session), userId, flagId, reason);
            redirect.addFlashAttribute("successMessage",
                    "Ban requested. A second member must approve it before it takes effect.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies";
    }

    @PostMapping("/users/ban-approve")
    public String approveBan(@RequestParam Long requestId, @RequestParam String note,
                             HttpSession session, RedirectAttributes redirect) {
        try {
            accounts.approveBan(admin(session), requestId, note);
            redirect.addFlashAttribute("successMessage", "Ban approved. The account is now banned.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/anomalies";
    }

    // Set at admin login. AdminAuthInterceptor keeps everyone else out of these pages.
    private String admin(HttpSession session) {
        return (String) session.getAttribute(AdminAuthInterceptor.SESSION_ADMIN);
    }
}
