package com.chipin.chipin.controller;

import com.chipin.chipin.dto.AssignDebtDueDateRequest;
import com.chipin.chipin.dto.DebtReminderDTO;
import com.chipin.chipin.dto.OverdueDashboardDTO;
import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.service.DebtReminderService;
import com.chipin.chipin.service.DebtSimplificationService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.Arrays;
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
    private final DebtSimplificationService debtService;

    public DebtReminderController(DebtReminderService reminderService,
                                  DebtSimplificationService debtService) {
        this.reminderService = reminderService;
        this.debtService = debtService;
    }

    @GetMapping
    public String viewRemindersPage(@RequestParam(defaultValue = "Mufliha") String currentUser,
                                    @RequestParam(required = false) String recipientFilter,
                                    @RequestParam(required = false) String prefillFrom,
                                    @RequestParam(required = false) String prefillTo,
                                    Model model) {
        OverdueDashboardDTO dashboard = reminderService.getOverdueDashboard(DEFAULT_GROUP_ID, currentUser, null);
        List<DebtReminderDTO> history = reminderService.getAuthorizedReminderHistory(
                DEFAULT_GROUP_ID, currentUser, recipientFilter);

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        model.addAttribute("recipientFilter", recipientFilter != null ? recipientFilter : "");
        model.addAttribute("dashboard", dashboard);
        model.addAttribute("history", history);
        model.addAttribute("dueSoonWindowDays", reminderService.getPreDeadlineDays());
        model.addAttribute("repeatDays", reminderService.getOverdueRepeatDays());
        model.addAttribute("defaultDueDays", reminderService.getDefaultDueDays());
        model.addAttribute("overview", debtService.getOverview(DEFAULT_GROUP_ID, DEMO_MEMBERS));

        if (!model.containsAttribute("assignForm")) {
            AssignDebtDueDateRequest form = new AssignDebtDueDateRequest();
            form.setFromUserId(prefillFrom);
            form.setToUserId(prefillTo != null ? prefillTo : currentUser);
            form.setDueDate(reminderService.currentLocalDate().plusDays(reminderService.getDefaultDueDays()));
            model.addAttribute("assignForm", form);
        }

        return "reminders";
    }

    @PostMapping("/due-dates")
    public String assignDueDate(@RequestParam String currentUser,
                                @Valid @ModelAttribute("assignForm") AssignDebtDueDateRequest form,
                                BindingResult bindingResult,
                                RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            String msg = bindingResult.getAllErrors().get(0).getDefaultMessage();
            redirectAttributes.addFlashAttribute("errorMessage", msg);
            redirectAttributes.addFlashAttribute("assignForm", form);
            return "redirect:/reminders?currentUser=" + currentUser;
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
                    "Due date saved for " + form.getFromUserId() + " → " + form.getToUserId() + " (" + form.getDueDate() + ")."
            );
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            redirectAttributes.addFlashAttribute("assignForm", form);
        }

        return "redirect:/reminders?currentUser=" + currentUser;
    }

    @PostMapping("/run")
    public String runReminders(@RequestParam String currentUser,
                               RedirectAttributes redirectAttributes) {
        try {
            reminderService.getOverdueDashboard(DEFAULT_GROUP_ID, currentUser, null);
            List<DebtReminder> emitted = reminderService.processReminders(DEFAULT_GROUP_ID, null);
            redirectAttributes.addFlashAttribute(
                    "successMessage",
                    "Smart reminder scan completed: " + emitted.size() + " new reminder(s) created."
            );
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reminders?currentUser=" + currentUser;
    }

    @PostMapping("/{reminderId}/acknowledge")
    public String acknowledgeReminder(@PathVariable Long reminderId,
                                      @RequestParam String currentUser,
                                      RedirectAttributes redirectAttributes) {
        try {
            reminderService.acknowledgeReminder(DEFAULT_GROUP_ID, reminderId, currentUser);
            redirectAttributes.addFlashAttribute("successMessage", "Reminder #" + reminderId + " marked as acknowledged.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/reminders?currentUser=" + currentUser;
    }
}
