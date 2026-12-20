package com.chipin.chipin.controller;

import com.chipin.chipin.dto.SchedulerOverview;
import com.chipin.chipin.model.SettlementSchedule;
import com.chipin.chipin.model.SettlementScheduleRun;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.SchedulerCalendar;
import com.chipin.chipin.service.SettlementDateCalculator;
import com.chipin.chipin.service.SettlementSchedulerService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Supplier;

// Feature 4: Settlement Scheduler. Settles the group's balances on a schedule, such as the end of each month.
// The signed-in member, group and members come from the login session, never from the URL or a fixed list.
@Controller
@RequestMapping("/settlement-scheduler")
public class SettlementSchedulerController {

    private final SettlementSchedulerService schedulerService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public SettlementSchedulerController(SettlementSchedulerService schedulerService,
                                         BillWorkspaceService workspaces,
                                         CurrentUserAdvice userAdvice) {
        this.schedulerService = schedulerService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewSchedulerPage(@RequestParam(required = false) String month,
                                    HttpSession session, Model model) {
        LocalDate today = LocalDate.now();
        BillWorkspace ws = workspace(session);
        SchedulerOverview overview = schedulerService.getOverview(ws.groupId(), ws.members(), today);
        model.addAttribute("overview", overview);
        model.addAttribute("calendar", SchedulerCalendar.build(parseMonth(month, today), overview.getSchedules(), today));
        model.addAttribute("members", ws.members());
        model.addAttribute("today", today);
        return "settlement-scheduler";
    }

    // "?month=2026-12" picks the calendar month; anything else shows the current month.
    private static YearMonth parseMonth(String month, LocalDate today) {
        if (month == null || month.isBlank()) {
            return YearMonth.from(today);
        }
        try {
            return YearMonth.parse(month.trim());
        } catch (DateTimeParseException e) {
            return YearMonth.from(today);
        }
    }

    @PostMapping("/create")
    public String create(@RequestParam String frequency,
                         @RequestParam(defaultValue = "5") int weekday,
                         @RequestParam(defaultValue = "0") int monthDay,
                         @RequestParam String runMode,
                         HttpSession session,
                         RedirectAttributes redirectAttributes) {
        return respond(redirectAttributes, () -> {
            BillWorkspace ws = workspace(session);
            int day = SettlementDateCalculator.WEEKLY.equals(frequency) ? weekday : monthDay;
            SettlementSchedule created = schedulerService.createSchedule(ws.groupId(),
                    userAdvice.resolveCurrentUser(session), frequency, day, runMode, ws.members(), LocalDate.now());
            return "Schedule saved. " + SettlementDateCalculator.describe(frequency, day)
                    + ", first on " + created.getNextRunDate() + ".";
        });
    }

    @PostMapping("/{id}/run-now")
    public String runNow(@PathVariable Long id, HttpSession session,
                         RedirectAttributes redirectAttributes) {
        return respond(redirectAttributes, () -> {
            schedulerService.requireScheduleInGroup(id, workspace(session).groupId());
            SettlementScheduleRun run = schedulerService.runNow(id, LocalDate.now());
            return run.getNote();
        });
    }

    @PostMapping("/run-due")
    public String runDue(RedirectAttributes redirectAttributes) {
        return respond(redirectAttributes, () -> {
            List<SettlementScheduleRun> runs = schedulerService.runDueSchedules(LocalDate.now());
            return runs.isEmpty() ? "Nothing is due today." : "Ran " + runs.size() + " due schedule(s).";
        });
    }

    @PostMapping("/{id}/toggle")
    public String toggle(@PathVariable Long id, @RequestParam boolean active, HttpSession session,
                         RedirectAttributes redirectAttributes) {
        return respond(redirectAttributes, () -> {
            schedulerService.requireScheduleInGroup(id, workspace(session).groupId());
            schedulerService.setActive(id, active, LocalDate.now());
            return active ? "Schedule resumed." : "Schedule paused.";
        });
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, HttpSession session,
                         RedirectAttributes redirectAttributes) {
        return respond(redirectAttributes, () -> {
            schedulerService.requireScheduleInGroup(id, workspace(session).groupId());
            schedulerService.deleteSchedule(id);
            return "Schedule deleted.";
        });
    }

    @PostMapping("/reminders/{id}/done")
    public String reminderDone(@PathVariable Long id, HttpSession session,
                               RedirectAttributes redirectAttributes) {
        return respond(redirectAttributes, () -> {
            schedulerService.requireReminderInGroup(id, workspace(session).groupId());
            schedulerService.markReminderDone(id);
            return "Reminder marked as done.";
        });
    }

    // Runs an action, then comes back to the page with a success or error message.
    private String respond(RedirectAttributes redirectAttributes, Supplier<String> action) {
        try {
            redirectAttributes.addFlashAttribute("successMessage", action.get());
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/settlement-scheduler";
    }
}
