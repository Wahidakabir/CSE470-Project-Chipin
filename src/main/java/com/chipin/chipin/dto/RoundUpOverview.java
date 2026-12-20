package com.chipin.chipin.dto;

import com.chipin.chipin.model.RoundUpSaving;
import com.chipin.chipin.model.RoundUpSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

// Everything the round-up page shows for one member.
public class RoundUpOverview {

    private final RoundUpSettings settings;
    private final BigDecimal mySavedTotal;       // everything this member has saved
    private final BigDecimal myPersonalTotal;    // the part that went to personal goals
    private final BigDecimal groupGoalTotal;     // what all members sent to group goals
    private final List<RoundUpSaving> myHistory;
    private final List<RoundUpResult> examples;  // what the current rules do to sample payments
    private final boolean weekendToday;
    private final List<GoalTotal> goals;         // this member's personal goals plus the group's goals

    public RoundUpOverview(RoundUpSettings settings, BigDecimal mySavedTotal, BigDecimal myPersonalTotal,
                           BigDecimal groupGoalTotal, List<RoundUpSaving> myHistory,
                           List<RoundUpResult> examples, boolean weekendToday,
                           List<GoalTotal> goals) {
        this.settings = settings;
        this.mySavedTotal = mySavedTotal;
        this.myPersonalTotal = myPersonalTotal;
        this.groupGoalTotal = groupGoalTotal;
        this.myHistory = myHistory;
        this.examples = examples;
        this.weekendToday = weekendToday;
        this.goals = goals;
    }

    public RoundUpSettings getSettings() { return settings; }
    public BigDecimal getMySavedTotal() { return mySavedTotal; }
    public BigDecimal getMyPersonalTotal() { return myPersonalTotal; }
    public BigDecimal getGroupGoalTotal() { return groupGoalTotal; }
    public List<RoundUpSaving> getMyHistory() { return myHistory; }
    public List<RoundUpResult> getExamples() { return examples; }
    public boolean isWeekendToday() { return weekendToday; }
    public List<GoalTotal> getGoals() { return goals; }
    public int getPaymentCount() { return myHistory.size(); }

    // ---- milestone progress: how close the member is to the next round saving target ----

    private static final int[] MILESTONES = {50, 100, 250, 500, 1000, 2500, 5000, 10000};

    // The next target above what has been saved (50, 100, 250 ... then every 5000).
    public BigDecimal getNextMilestone() {
        for (int m : MILESTONES) {
            if (mySavedTotal.compareTo(BigDecimal.valueOf(m)) < 0) {
                return BigDecimal.valueOf(m);
            }
        }
        BigDecimal step = BigDecimal.valueOf(5000);
        return mySavedTotal.divideToIntegralValue(step).add(BigDecimal.ONE).multiply(step);
    }

    // The target just passed, where this stretch of the bar starts.
    public BigDecimal getPreviousMilestone() {
        BigDecimal previous = BigDecimal.ZERO;
        for (int m : MILESTONES) {
            if (BigDecimal.valueOf(m).compareTo(getNextMilestone()) < 0) {
                previous = BigDecimal.valueOf(m);
            }
        }
        if (getNextMilestone().compareTo(BigDecimal.valueOf(10000)) > 0) {
            previous = getNextMilestone().subtract(BigDecimal.valueOf(5000)).max(BigDecimal.valueOf(10000));
        }
        return previous;
    }

    // 0 to 100: how far through the current stretch.
    public int getMilestonePercent() {
        BigDecimal span = getNextMilestone().subtract(getPreviousMilestone());
        BigDecimal done = mySavedTotal.subtract(getPreviousMilestone());
        return done.multiply(BigDecimal.valueOf(100)).divide(span, 0, RoundingMode.DOWN).intValue();
    }

    public BigDecimal getToNextMilestone() {
        return getNextMilestone().subtract(mySavedTotal);
    }

    // ---- recent savings chart ----

    private static final int RECENT = 10;

    // The latest round-ups, oldest first, so the chart reads left to right in time.
    public List<RoundUpSaving> getRecentSavings() {
        List<RoundUpSaving> newestFirst = new ArrayList<>(myHistory);
        newestFirst.sort(Comparator.comparing(RoundUpSaving::getCreatedAt,
                Comparator.nullsFirst(Comparator.naturalOrder())).reversed());
        List<RoundUpSaving> recent = new ArrayList<>(newestFirst.subList(0, Math.min(RECENT, newestFirst.size())));
        Collections.reverse(recent);
        return recent;
    }

    // Bar height as a percentage (10 to 100), scaled so the biggest recent saving fills the chart.
    public int getRecentBarHeight(RoundUpSaving saving) {
        BigDecimal largest = BigDecimal.ZERO;
        for (RoundUpSaving s : getRecentSavings()) {
            largest = largest.max(s.getTotalSaved());
        }
        if (largest.signum() == 0) {
            return 10;
        }
        int height = saving.getTotalSaved().multiply(BigDecimal.valueOf(100))
                .divide(largest, 0, RoundingMode.HALF_UP).intValue();
        return Math.max(10, height);
    }
}
