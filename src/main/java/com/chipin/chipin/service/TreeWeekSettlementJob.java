package com.chipin.chipin.service;

import com.chipin.chipin.model.WeeklyReward;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

// Settles the previous week every Monday just after midnight (Dhaka time), and once when the app starts.
@Component
public class TreeWeekSettlementJob {

    private static final Logger log = LoggerFactory.getLogger(TreeWeekSettlementJob.class);
    private static final String GROUP_ID = "group_01";
    private static final List<String> MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final WeeklyTreeSettlement settlement;

    public TreeWeekSettlementJob(WeeklyTreeSettlement settlement) {
        this.settlement = settlement;
    }

    @Scheduled(cron = "0 30 0 * * MON", zone = "Asia/Dhaka")
    public void runWeekly() {
        settlePreviousWeek("weekly job");
    }

    @EventListener(ContextRefreshedEvent.class)
    public void runAtStartup() {
        settlePreviousWeek("startup check");
    }

    private void settlePreviousWeek(String reason) {
        try {
            LocalDate previous = TreeWeek.previousWeekStart(TreeWeek.currentWeekStart());
            if (settlement.isSettled(GROUP_ID, previous)) {
                return;
            }
            WeeklyReward outcome = settlement.settle(GROUP_ID, previous, MEMBERS);
            log.info("Tree week {} ({}) settled: {}", previous, reason, outcome.getStatus());
        } catch (RuntimeException e) {
            // A failure here must never stop the app from starting.
            log.warn("Tree week settlement ({}) could not run: {}", reason, e.getMessage());
        }
    }
}