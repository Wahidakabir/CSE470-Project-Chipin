package com.chipin.chipin.controller;

import com.chipin.chipin.dto.AssignDebtDueDateRequest;
import com.chipin.chipin.dto.DebtReminderDTO;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.service.DebtReminderService;
import jakarta.validation.Valid;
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
 */
@Controller
@RequestMapping("/reminders")
public class DebtReminderController {

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final DebtReminderService reminderService;

    public DebtReminderController(DebtReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @GetMapping
    public String viewRemindersPage(@RequestParam(defaultValue = "Mufliha") String currentUser,
                                    @RequestParam(required = false) String recipientFilter,
                                    @RequestParam(required = false) String prefillFrom,
                                    @RequestParam(required = false) String prefillTo,
                                    Model model) {
        OverdueDashboardDTO dashboard = null;
        List<DebtReminderDTO> history = Collections.emptyList();
        int dueSoonDays = 3;
        int repeatDays = 3;
        int defaultDueDays = 7;
        LocalDate baseDate = LocalDate.now();

        try {
            if (reminderService != null) {
                try { defaultDueDays = reminderService.getDefaultDueDays(); } catch (Exception ignored) {}
                try { dueSoonDays = reminderService.getPreDeadlineDays(); } catch (Exception ignored) {}
                try { repeatDays = reminderService.getOverdueRepeatDays(); } catch (Exception ignored) {}
                try {
                    LocalDate d = reminderService.currentLocalDate();
                    if (d != null) baseDate = d;
                } catch (Exception ignored) {}
                dashboard = reminderService.getOverdueDashboard(DEFAULT_GROUP_ID, currentUser, null);
                List<DebtReminderDTO> fetched = reminderService.getAuthorizedReminderHistory(
                        DEFAULT_GROUP_ID, currentUser, recipientFilter);
                if (fetched != null) {
                    history = fetched;
                }
            }
        } catch (Exception ex) {
            model.addAttribute("errorMessage", "Could not load reminder details: " + ex.getMessage());
        }

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        model.addAttribute("recipientFilter", recipientFilter != null ? recipientFilter : "");
        model.addAttribute("dashboard", dashboard);
        model.addAttribute("history", history);
        model.addAttribute("dueSoonWindowDays", dueSoonDays);
        model.addAttribute("repeatDays", repeatDays);
        model.addAttribute("defaultDueDays", defaultDueDays);

        if (!model.containsAttribute("assignForm")) {
            AssignDebtDueDateRequest form = new AssignDebtDueDateRequest();
            form.setFromUserId(prefillFrom);
            form.setToUserId(prefillTo != null ? prefillTo : currentUser);
            form.setDueDate(baseDate.plusDays(defaultDueDays));
            model.addAttribute("assignForm", form);
        }

        return "reminders";
    }

    @PostMapping("/due-dates")
    public String assignDueDate(@RequestParam String currentUser,
                                @Valid @ModelAttribute("assignForm") AssignDebtDueDateRequest form,
                                BindingResult bindingResult,
                                RedirectAttributes redirectAttributes) {
        redirectAttributes.addAttribute("currentUser", currentUser);
        if (bindingResult.hasErrors()) {
            String msg = bindingResult.getAllErrors().get(0).getDefaultMessage();
            redirectAttributes.addFlashAttribute("errorMessage", msg);
            redirectAttributes.addFlashAttribute("assignForm", form);
            return "redirect:/reminders";
        }

        try {
            reminderService.assignDueDate(
                    DEFAULT_GROUP_ID,
                    currentUser,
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
    public String runReminders(@RequestParam String currentUser,
                               RedirectAttributes redirectAttributes) {
        redirectAttributes.addAttribute("currentUser", currentUser);
        try {
            reminderService.authorizeGroupMember(DEFAULT_GROUP_ID, currentUser);
            List<DebtReminder> emitted = reminderService.processReminders(DEFAULT_GROUP_ID, null);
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
                              @RequestParam String currentUser,
                              RedirectAttributes redirectAttributes) {
        redirectAttributes.addAttribute("currentUser", currentUser);
        try {
            reminderService.acknowledgeReminder(DEFAULT_GROUP_ID, id, currentUser);
            redirectAttributes.addFlashAttribute("successMessage", "Reminder #" + id + " acknowledged.");
        } catch (Exception ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reminders";
    }
}