package com.chipin.chipin.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

// Runs the scan every night, and once at startup. Failures are logged and never stop the app.
// @EnableScheduling is already switched on by SettlementSchedulerJob.
@Component
public class AnomalyNightlyJob {

    private static final Logger log = LoggerFactory.getLogger(AnomalyNightlyJob.class);

    private final AnomalyScanService scan;

    public AnomalyNightlyJob(AnomalyScanService scan) {
        this.scan = scan;
    }

    @Scheduled(cron = "${chipin.anomaly.cron:0 30 2 * * *}")
    public void runNightly() {
        runSafely("nightly");
    }

    @EventListener(ContextRefreshedEvent.class)
    public void runAtStartup() {
        runSafely("startup");
    }

    private void runSafely(String reason) {
        try {
            int checked = scan.scan(LocalDateTime.now());
            log.info("Anomaly scan ({}): checked {} record(s).", reason, checked);
        } catch (RuntimeException e) {
            log.warn("Anomaly scan ({}) could not run: {}", reason, e.getMessage());
        }
    }
}