package com.chipin.chipin.service;

import com.chipin.chipin.dto.DashboardSummary;
import com.chipin.chipin.dto.DebtOverview;
import com.chipin.chipin.dto.FeatureLink;
import com.chipin.chipin.dto.FeatureSection;
import com.chipin.chipin.dto.SchedulerOverview;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// Dashboard: one list of every feature page, plus a few live numbers.
// It only reads from other services, so it changes nothing in any feature.
@Service
public class DashboardService {

    private final DebtSimplificationService debtService;
    private final SettlementSchedulerService schedulerService;

    public DashboardService(DebtSimplificationService debtService, SettlementSchedulerService schedulerService) {
        this.debtService = debtService;
        this.schedulerService = schedulerService;
    }

    // The list of feature pages, grouped by what a member is trying to do.
    public List<FeatureSection> getSections() {
        return List.of(
                new FeatureSection("Settle up", "Work out who owes whom and pay it off.", List.of(
                        new FeatureLink("Debt simplification", "Fewer payments, with a graph of who pays whom.", "/debts"),
                        new FeatureLink("Itemized bills", "Split a receipt item by item, with tax and tips shared fairly.", "/bills"),
                        new FeatureLink("Round-up savings", "Turn the small change from payments into savings.", "/roundup"),
                        new FeatureLink("Settlement scheduler", "Remind or pay everyone on a weekly or monthly schedule.", "/settlement-scheduler"),
                        new FeatureLink("Payment verification", "Send proof of payment and let the receiver confirm it.", "/verifications"),
                        new FeatureLink("Installment repayment", "Pay a debt back in parts and track each one.", "/installments"))),
                new FeatureSection("Plan and save", "Keep spending in check and build up money together.", List.of(
                        new FeatureLink("Recurring expenses", "Rent, bills and other costs that repeat.", "/recurring"),
                        new FeatureLink("Group budget", "Set limits by category and watch spending.", "/budgets"),
                        new FeatureLink("Savings goals", "Save together and track each milestone.", "/savings"),
                        new FeatureLink("Financial health score", "A score for budgets, voting and emergency readiness.", "/health-score"),
                        new FeatureLink("Loan and savings planner", "Work out loan payments and savings growth, and compare options.", "/planner"))),
                new FeatureSection("Decide together", "Big spending and surprises, handled as a group.", List.of(
                        new FeatureLink("Expense voting", "Approve or reject large shared expenses.", "/voting"),
                        new FeatureLink("Emergency fund", "Collect urgent money fast and watch the pool fill.", "/emergency"),
                        new FeatureLink("Receipt vault", "Keep receipts and verify them against expenses.", "/receipts"))),
                new FeatureSection("Own and learn", "Things you share, and a little reward for green habits.", List.of(
                        new FeatureLink("Shared assets", "Ownership shares, usage costs, buy-ins and buyouts.", "/assets"),
                        new FeatureLink("Eco quiz", "Answer eco questions and earn green credits.", "/eco-quiz"),
                        new FeatureLink("Trust score", "Your trust level and every event behind it.", "/trust"),
                        new FeatureLink("Anomaly review", "Admin review of suspicious activity.", "/anomalies"),
                        new FeatureLink("Forest", "Plant trees with green credits and see the weekly leaderboard.", "/forest"))));
    }               

    public int getFeatureCount() {
        return getSections().stream().mapToInt(s -> s.getFeatures().size()).sum();
    }

    // Live numbers for the top of the page.
    public DashboardSummary getSummary(String groupId, List<String> members, LocalDate today) {
        DebtOverview debts = debtService.getOverview(groupId, members);
        SchedulerOverview scheduler = schedulerService.getOverview(groupId, members, today);

        BigDecimal toSettle = scheduler.getTotalNeededNow();
        int active = 0;
        LocalDate next = null;
        for (var schedule : scheduler.getSchedules()) {
            if (schedule.isActive()) {
                active++;
                if (schedule.getNextRunDate() != null && (next == null || schedule.getNextRunDate().isBefore(next))) {
                    next = schedule.getNextRunDate();
                }
            }
        }
        return new DashboardSummary(toSettle, debts.getSimplifiedPayments().size(),
                scheduler.getOpenReminders().size(), active, next);
    }
}
