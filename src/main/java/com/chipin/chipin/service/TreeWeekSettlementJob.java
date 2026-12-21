package com.chipin.chipin.service;

import com.chipin.chipin.model.AppGroup;
import com.chipin.chipin.model.WeeklyReward;
import com.chipin.chipin.repository.AppGroupRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

// Settles the previous week for every real group, every Monday after midnight (Dhaka time), and at startup.
@Component
public class TreeWeekSettlementJob {

    private static final Logger log = LoggerFactory.getLogger(TreeWeekSettlementJob.class);

    private final WeeklyTreeSettlement settlement;
    private final AppGroupRepository groups;
    private final MemberDirectory directory;

    public TreeWeekSettlementJob(WeeklyTreeSettlement settlement, AppGroupRepository groups,
                                 MemberDirectory directory) {
        this.settlement = settlement;
        this.groups = groups;
        this.directory = directory;
    }

    @Scheduled(cron = "0 30 0 * * MON", zone = "Asia/Dhaka")
    public void runWeekly() {
        settleAll("weekly job");
    }

    @EventListener(ContextRefreshedEvent.class)
    public void runAtStartup() {
        settleAll("startup check");
    }

    private void settleAll(String reason) {
        LocalDate previous = TreeWeek.previousWeekStart(TreeWeek.currentWeekStart());
        for (AppGroup g : groups.findAll()) {
            try {
                if (settlement.isSettled(g.getWorkspaceKey(), previous)) {
                    continue;
                }
                WeeklyReward outcome = settlement.settle(g.getWorkspaceKey(), previous,
                        directory.membersOf(g.getWorkspaceKey(), g.getOwnerUsername()));
                log.info("Tree week {} for {} ({}) settled: {}", previous, g.getName(), reason, outcome.getStatus());
            } catch (RuntimeException e) {
                // One group failing must never stop the others or the app from starting.
                log.warn("Tree week settlement for {} ({}) could not run: {}", g.getName(), reason, e.getMessage());
            }
        }
    }
}