package com.chipin.chipin.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

// The few live numbers shown at the top of the dashboard.
public class DashboardSummary {

    private final BigDecimal amountToSettle;
    private final int paymentsNeeded;
    private final int openReminders;
    private final int activeSchedules;
    private final LocalDate nextScheduledRun;

    public DashboardSummary(BigDecimal amountToSettle, int paymentsNeeded, int openReminders,
                            int activeSchedules, LocalDate nextScheduledRun) {
        this.amountToSettle = amountToSettle;
        this.paymentsNeeded = paymentsNeeded;
        this.openReminders = openReminders;
        this.activeSchedules = activeSchedules;
        this.nextScheduledRun = nextScheduledRun;
    }

    public BigDecimal getAmountToSettle() { return amountToSettle; }
    public int getPaymentsNeeded() { return paymentsNeeded; }
    public int getOpenReminders() { return openReminders; }
    public int getActiveSchedules() { return activeSchedules; }
    public LocalDate getNextScheduledRun() { return nextScheduledRun; }
    public boolean isSettledUp() { return paymentsNeeded == 0; }
}
