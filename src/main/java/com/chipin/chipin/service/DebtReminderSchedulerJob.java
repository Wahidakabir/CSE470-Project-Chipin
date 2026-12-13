package com.chipin.chipin.service;

import com.chipin.chipin.model.DebtReminder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Feature 14 scheduled job: evaluates overdue debts and emits idempotent in-app reminders daily
 * and at startup (safe against repeated runs and database errors on boot).
 */
@Component
public class DebtReminderSchedulerJob {

    private static final Logger log = LoggerFactory.getLogger(DebtReminderSchedulerJob.class);

    private final DebtReminderService reminderService;

    public DebtReminderSchedulerJob(DebtReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @Scheduled(cron = "${chipin.reminders.cron:0 0 8 * * *}")
    public void runDaily() {
        runReminders("daily check");
    }

    @EventListener(ContextRefreshedEvent.class)
    public void runAtStartup() {
        runReminders("startup check");
    }

    private void runReminders(String reason) {
        try {
            List<DebtReminder> created = reminderService.processAllTrackedGroups(reminderService.currentLocalDate());
            if (!created.isEmpty()) {
                log.info("Debt reminder job ({}): created {} reminder(s).", reason, created.size());
            }
        } catch (RuntimeException e) {
            log.warn("Debt reminder job ({}) could not complete: {}", reason, e.getMessage());
        }
    }
}
