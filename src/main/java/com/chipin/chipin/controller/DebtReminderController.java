package com.chipin.chipin.controller;

import com.chipin.chipin.dto.AssignDebtDueDateRequest;
import com.chipin.chipin.dto.DebtReminderDTO;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.DebtReminderService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * MVC controller for Feature 14: Smart Debt Reminder and Overdue Management.
 * Uses authenticated session identity and dynamic active workspace resolution in production.
 */
@Controller
@RequestMapping("/reminders")
public class DebtReminderController {

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final DebtReminderService reminderService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    @Autowired
    public DebtReminderController(DebtReminderService reminderService,
                                  BillWorkspaceService workspaces,
                                  CurrentUserAdvice userAdvice) {
        this.reminderService = reminderService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    public DebtReminderController(DebtReminderService reminderService) {
        this(reminderService, null, null);
    }

    private String resolveEffectiveUser(HttpSession session, String paramUser) {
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
        String effective = resolveEffectiveUser(session, null);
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

    private void attachLegacyRedirectUser(RedirectAttributes redirectAttributes, String currentUser) {
        if (userAdvice == null && currentUser != null) {
            redirectAttributes.addAttribute("currentUser", currentUser);
        }
    }

    @GetMapping
    public String viewRemindersPage(@RequestParam(required = false) String currentUser,
                                    @RequestParam(required = false) String recipientFilter,
                                    @RequestParam(required = false) String prefillFrom,
                                    @RequestParam(required = false) String prefillTo,
                                    HttpSession session,
                                    Model model) {
        String effectiveUser = resolveEffectiveUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }

        OverdueDashboardDTO dashboard = null;
        List<DebtReminderDTO> history = Collections.emptyList();
        List<String> members = DEMO_MEMBERS;
        int dueSoonDays = 3;
        int repeatDays = 3;
        int defaultDueDays = 7;
        LocalDate baseDate = LocalDate.now();

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            members = ws.members();
            if (reminderService != null) {
                try { defaultDueDays = reminderService.getDefaultDueDays(); } catch (Exception ignored) {}
                try { dueSoonDays = reminderService.getPreDeadlineDays(); } catch (Exception ignored) {}
                try { repeatDays = reminderService.getOverdueRepeatDays(); } catch (Exception ignored) {}
                try {
                    LocalDate d = reminderService.currentLocalDate();
                    if (d != null) baseDate = d;
                } catch (Exception ignored) {}
                dashboard = reminderService.getOverdueDashboard(ws.groupId(), effectiveUser, null);
                List<DebtReminderDTO> fetched = reminderService.getAuthorizedReminderHistory(
                        ws.groupId(), effectiveUser, recipientFilter);
                if (fetched != null) {
                    history = fetched;
                }
            }
        } catch (Exception ex) {
            model.addAttribute("errorMessage", "Could not load reminder details: " + ex.getMessage());
        }

        model.addAttribute("currentUser", effectiveUser);
        model.addAttribute("members", members);
        model.addAttribute("recipientFilter", recipientFilter != null ? recipientFilter : "");
        model.addAttribute("dashboard", dashboard);
        model.addAttribute("history", history);
        model.addAttribute("dueSoonWindowDays", dueSoonDays);
        model.addAttribute("repeatDays", repeatDays);
        model.addAttribute("defaultDueDays", defaultDueDays);

        if (!model.containsAttribute("assignForm")) {
            AssignDebtDueDateRequest form = new AssignDebtDueDateRequest();
            form.setFromUserId(prefillFrom);
            form.setToUserId(prefillTo != null ? prefillTo : effectiveUser);
            form.setDueDate(baseDate.plusDays(defaultDueDays));
            model.addAttribute("assignForm", form);
        }

        return "reminders";
    }

    @PostMapping("/due-dates")
    public String assignDueDate(@RequestParam(required = false) String currentUser,
                                @Valid @ModelAttribute("assignForm") AssignDebtDueDateRequest form,
                                BindingResult bindingResult,
                                HttpSession session,
                                RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveEffectiveUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        attachLegacyRedirectUser(redirectAttributes, currentUser);
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/reminders";
        }
        if (bindingResult.hasErrors()) {
            String msg = bindingResult.getAllErrors().get(0).getDefaultMessage();
            redirectAttributes.addFlashAttribute("errorMessage", msg);
            redirectAttributes.addFlashAttribute("assignForm", form);
            return "redirect:/reminders";
        }

        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            reminderService.assignDueDate(
                    ws.groupId(),
                    effectiveUser,
                    form.getFromUserId(),
                    form.getToUserId(),
                    form.getDueDate(),
                    null,
                    form.getNote()
            );
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Due date saved for " + form.getFromUserId() + " -> " + form.getToUserId() + " (" + form.getDueDate() + ")."
            );
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            redirectAttributes.addFlashAttribute("assignForm", form);
        }
        return "redirect:/reminders";
    }

    @PostMapping({"/run", "/run-due-check"})
    public String runReminders(@RequestParam(required = false) String currentUser,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveEffectiveUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        attachLegacyRedirectUser(redirectAttributes, currentUser);
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/reminders";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            reminderService.authorizeGroupMember(ws.groupId(), effectiveUser);
            List<DebtReminder> emitted = reminderService.processReminders(ws.groupId(), null);
            int created = emitted != null ? emitted.size() : 0;
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Smart reminder scan completed: " + created + " new reminder(s) created."
            );
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reminders";
    }

    @PostMapping("/{id}/acknowledge")
    public String acknowledge(@PathVariable Long id,
                              @RequestParam(required = false) String currentUser,
                              HttpSession session,
                              RedirectAttributes redirectAttributes) {
        String effectiveUser = resolveEffectiveUser(session, currentUser);
        if (effectiveUser == null) {
            return "redirect:/login";
        }
        attachLegacyRedirectUser(redirectAttributes, currentUser);
        if (isSpoofedUser(session, currentUser)) {
            redirectAttributes.addFlashAttribute("errorMessage", "Access denied: cannot act as another user.");
            return "redirect:/reminders";
        }
        try {
            BillWorkspace ws = resolveWorkspace(session, effectiveUser);
            reminderService.acknowledgeReminder(ws.groupId(), id, effectiveUser);
            redirectAttributes.addFlashAttribute("successMessage", "Reminder #" + id + " acknowledged.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reminders";
    }
}
