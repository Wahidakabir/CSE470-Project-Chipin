package com.chipin.chipin.dto;

import com.chipin.chipin.model.PlannerScenario;
import com.chipin.chipin.model.PlannerScenario.Type;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;

// A scenario with its calculated numbers and the labels the pages show. Nothing here is stored.
public class PlannerResult {
    private final PlannerScenario scenario;
    private final BigDecimal periodicAmount;   // loan: payment. savings/goal: monthly deposit. fixed deposit: lump sum
    private final BigDecimal totalPaid;        // loan: all payments. others: all deposits
    private final BigDecimal totalInterest;
    private final BigDecimal endAmount;        // loan: 0. others: final amount
    private final List<PlannerRow> rows;
    private final Integer monthsSaved;         // loan with an extra payment only
    private final BigDecimal interestSaved;    // loan with an extra payment only
    private final BigDecimal effectiveRatePercent; // flat loan only: the real yearly rate

    public PlannerResult(PlannerScenario scenario, BigDecimal periodicAmount, BigDecimal totalPaid,
                         BigDecimal totalInterest, BigDecimal endAmount, List<PlannerRow> rows,
                         Integer monthsSaved, BigDecimal interestSaved, BigDecimal effectiveRatePercent) {
        this.scenario = scenario;
        this.periodicAmount = periodicAmount;
        this.totalPaid = totalPaid;
        this.totalInterest = totalInterest;
        this.endAmount = endAmount;
        this.rows = rows;
        this.monthsSaved = monthsSaved;
        this.interestSaved = interestSaved;
        this.effectiveRatePercent = effectiveRatePercent;
    }

    public PlannerScenario getScenario() { return scenario; }
    public BigDecimal getPeriodicAmount() { return periodicAmount; }
    public BigDecimal getTotalPaid() { return totalPaid; }
    public BigDecimal getTotalInterest() { return totalInterest; }
    public BigDecimal getEndAmount() { return endAmount; }
    public List<PlannerRow> getRows() { return rows; }
    public Integer getMonthsSaved() { return monthsSaved; }
    public BigDecimal getInterestSaved() { return interestSaved; }
    public BigDecimal getEffectiveRatePercent() { return effectiveRatePercent; }
    public int getPayoffMonths() { return rows.size(); }

    public boolean isLoan() { return scenario.getType() == Type.LOAN; }
    public boolean isGoal() { return scenario.getType() == Type.GOAL; }
    public boolean isFixedDeposit() { return scenario.getType() == Type.FIXED_DEPOSIT; }
    public boolean isFlatLoan() {
        return isLoan() && scenario.getRateMode() == PlannerScenario.RateMode.FLAT;
    }

    public String getTypeLabel() {
        return switch (scenario.getType()) {
            case LOAN -> "Loan";
            case SAVINGS -> "Savings plan";
            case GOAL -> "Savings goal";
            case FIXED_DEPOSIT -> "Fixed deposit";
        };
    }

    public String getAmountLabel() {
        return switch (scenario.getType()) {
            case LOAN -> "Loan amount (৳)";
            case SAVINGS -> "Monthly deposit (৳)";
            case GOAL -> "Target amount to reach (৳)";
            case FIXED_DEPOSIT -> "Lump sum to deposit (৳)";
        };
    }

    public String getPeriodicLabel() {
        return switch (scenario.getType()) {
            case LOAN -> "Monthly payment";
            case SAVINGS -> "Monthly deposit";
            case GOAL -> "Deposit needed each month";
            case FIXED_DEPOSIT -> "Lump sum";
        };
    }

    public String getTotalPaidLabel() { return isLoan() ? "Total paid" : "Total deposited"; }
    public String getTotalInterestLabel() { return isLoan() ? "Total interest" : "Interest earned"; }

    public String getEndLabel() {
        return switch (scenario.getType()) {
            case LOAN -> "Balance at the end";
            case SAVINGS -> "Final amount";
            case GOAL -> "Amount reached";
            case FIXED_DEPOSIT -> "Amount at maturity";
        };
    }

    // One sentence describing the scenario, shown under the page title.
    public String getSummary() {
        String rate = scenario.getAnnualRatePercent() + "% a year";
        String months = scenario.getMonths() + " months";
        String text = switch (scenario.getType()) {
            case LOAN -> "Loan of ৳" + scenario.getAmount() + " at " + rate + " ("
                    + (isFlatLoan() ? "flat rate" : "reducing balance") + ") for " + months
                    + (scenario.getExtraPayment().signum() > 0
                        ? ", paying ৳" + scenario.getExtraPayment() + " extra each month" : "");
            case SAVINGS -> "Saving ৳" + scenario.getAmount() + " a month at " + rate + " for " + months;
            case GOAL -> "Goal of ৳" + scenario.getAmount() + " at " + rate + " within " + months;
            case FIXED_DEPOSIT -> "Fixed deposit of ৳" + scenario.getAmount() + " at " + rate + " for " + months
                    + ", compounded " + scenario.getCompounding().name().toLowerCase(Locale.ROOT);
        };
        return text + ". Status: " + scenario.getStatus() + ".";
    }
}