package com.chipin.chipin.service;

import com.chipin.chipin.dto.PlannerRow;
import com.chipin.chipin.model.PlannerScenario.Compounding;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure finance maths for Feature 20. No database or Spring code, so it is easy to test.
 * Interest is worked out each period on the balance at the start of the period and rounded to 2 decimals.
 */
public final class PlannerCalculator {

    private static final MathContext MC = new MathContext(20, RoundingMode.HALF_UP);
    private static final BigDecimal MONTHS_X_PERCENT = new BigDecimal("1200");
    private static final BigDecimal ONE_CENT = new BigDecimal("0.01");

    private PlannerCalculator() {}

    // Monthly rate as a fraction: 12% a year is 0.01.
    static BigDecimal monthlyRate(BigDecimal annualPercent) {
        return annualPercent.divide(MONTHS_X_PERCENT, MC);
    }

    // ---------- Reducing-balance loan ----------

    // P * r / (1 - (1 + r)^-n). With a 0% rate it is simply P / n.
    public static BigDecimal loanPayment(BigDecimal principal, BigDecimal annualPercent, int months) {
        BigDecimal r = monthlyRate(annualPercent);
        if (r.signum() == 0) {
            return principal.divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
        }
        BigDecimal growth = BigDecimal.ONE.add(r).pow(months, MC);
        return principal.multiply(r, MC).multiply(growth, MC)
                .divide(growth.subtract(BigDecimal.ONE), 2, RoundingMode.HALF_UP);
    }

    // Month-by-month loan table. The last payment is adjusted so the balance ends at exactly 0.
    public static List<PlannerRow> loanSchedule(BigDecimal principal, BigDecimal annualPercent, int months) {
        BigDecimal r = monthlyRate(annualPercent);
        BigDecimal payment = loanPayment(principal, annualPercent, months);
        BigDecimal balance = principal.setScale(2, RoundingMode.HALF_UP);
        List<PlannerRow> rows = new ArrayList<>();
        for (int m = 1; m <= months; m++) {
            BigDecimal interest = balance.multiply(r, MC).setScale(2, RoundingMode.HALF_UP);
            BigDecimal paid;
            BigDecimal principalPart;
            if (m == months) {
                principalPart = balance;
                paid = balance.add(interest);
            } else {
                paid = payment;
                principalPart = paid.subtract(interest);
            }
            balance = balance.subtract(principalPart);
            rows.add(new PlannerRow(m, paid, interest, principalPart, balance));
        }
        return rows;
    }

    // NEW: the same loan, but the member also pays "extra" every month. The loan ends sooner.
    public static List<PlannerRow> loanScheduleWithExtra(BigDecimal principal, BigDecimal annualPercent,
                                                         int months, BigDecimal extra) {
        BigDecimal r = monthlyRate(annualPercent);
        BigDecimal payment = loanPayment(principal, annualPercent, months);
        BigDecimal balance = principal.setScale(2, RoundingMode.HALF_UP);
        List<PlannerRow> rows = new ArrayList<>();
        for (int m = 1; m <= months; m++) {
            BigDecimal interest = balance.multiply(r, MC).setScale(2, RoundingMode.HALF_UP);
            BigDecimal due = balance.add(interest);
            BigDecimal paid = (m == months) ? due : payment.add(extra).min(due);
            BigDecimal principalPart = paid.subtract(interest);
            balance = balance.subtract(principalPart);
            rows.add(new PlannerRow(m, paid, interest, principalPart, balance));
            if (balance.signum() == 0) {
                break;
            }
        }
        return rows;
    }

    // ---------- NEW: flat-rate loan ----------

    // Flat interest is charged on the full amount for the whole term: P * rate * years.
    public static BigDecimal flatInterestTotal(BigDecimal principal, BigDecimal annualPercent, int months) {
        return principal.multiply(annualPercent).multiply(BigDecimal.valueOf(months))
                .divide(MONTHS_X_PERCENT, 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal flatPayment(BigDecimal principal, BigDecimal annualPercent, int months) {
        return principal.add(flatInterestTotal(principal, annualPercent, months))
                .divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_UP);
    }

    // Every month repays the same slice of principal and interest. The last month absorbs rounding.
    public static List<PlannerRow> flatSchedule(BigDecimal principal, BigDecimal annualPercent, int months) {
        BigDecimal n = BigDecimal.valueOf(months);
        BigDecimal totalInterest = flatInterestTotal(principal, annualPercent, months);
        BigDecimal monthlyInterest = totalInterest.divide(n, 2, RoundingMode.HALF_UP);
        BigDecimal monthlyPrincipal = principal.divide(n, 2, RoundingMode.HALF_UP);
        BigDecimal balance = principal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal interestLeft = totalInterest;
        List<PlannerRow> rows = new ArrayList<>();
        for (int m = 1; m <= months; m++) {
            BigDecimal principalPart = (m == months) ? balance : monthlyPrincipal;
            BigDecimal interest = (m == months) ? interestLeft : monthlyInterest;
            balance = balance.subtract(principalPart);
            interestLeft = interestLeft.subtract(interest);
            rows.add(new PlannerRow(m, principalPart.add(interest), interest, principalPart, balance));
        }
        return rows;
    }

    // NEW: the real yearly rate hidden inside a flat quote. It finds the reducing-balance rate that
    // gives the same monthly payment, by repeatedly narrowing a range (bisection).
    public static BigDecimal effectiveAnnualPercent(BigDecimal principal, BigDecimal totalPaid, int months) {
        double p = principal.doubleValue();
        double pay = totalPaid.doubleValue() / months;
        if (pay * months <= p) {
            return BigDecimal.ZERO.setScale(2);
        }
        double lo = 0.0;
        double hi = 1.0;
        for (int i = 0; i < 200; i++) {
            double mid = (lo + hi) / 2;
            double f = p * mid / (1 - Math.pow(1 + mid, -months));
            if (f < pay) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        return BigDecimal.valueOf(lo * 1200).setScale(2, RoundingMode.HALF_UP);
    }

    // ---------- Savings ----------

    // Deposit at the end of each month. Interest is earned on the balance from the month before.
    public static List<PlannerRow> savingsSchedule(BigDecimal deposit, BigDecimal annualPercent, int months) {
        BigDecimal r = monthlyRate(annualPercent);
        BigDecimal dep = deposit.setScale(2, RoundingMode.HALF_UP);
        BigDecimal balance = BigDecimal.ZERO.setScale(2);
        List<PlannerRow> rows = new ArrayList<>();
        for (int m = 1; m <= months; m++) {
            BigDecimal interest = balance.multiply(r, MC).setScale(2, RoundingMode.HALF_UP);
            balance = balance.add(interest).add(dep);
            rows.add(new PlannerRow(m, dep, interest, dep, balance));
        }
        return rows;
    }

    // NEW: the reverse question. How much must be deposited each month to reach the target?
    // D = target * r / ((1 + r)^n - 1), rounded up. Then it is nudged up by a cent at a time until the
    // rounded month-by-month table really reaches the target.
    public static BigDecimal goalDeposit(BigDecimal target, BigDecimal annualPercent, int months) {
        BigDecimal r = monthlyRate(annualPercent);
        BigDecimal deposit;
        if (r.signum() == 0) {
            deposit = target.divide(BigDecimal.valueOf(months), 2, RoundingMode.CEILING);
        } else {
            BigDecimal growth = BigDecimal.ONE.add(r).pow(months, MC);
            deposit = target.multiply(r, MC).divide(growth.subtract(BigDecimal.ONE), 2, RoundingMode.CEILING);
        }
        for (int i = 0; i < 1000; i++) {
            List<PlannerRow> rows = savingsSchedule(deposit, annualPercent, months);
            if (rows.get(rows.size() - 1).getBalance().compareTo(target) >= 0) {
                break;
            }
            deposit = deposit.add(ONE_CENT);
        }
        return deposit;
    }

    // ---------- NEW: fixed deposit ----------

    // A lump sum earns interest once per compounding period. The row's month is the end of that period.
    public static List<PlannerRow> fixedDepositSchedule(BigDecimal principal, BigDecimal annualPercent,
                                                        int months, Compounding compounding) {
        int periodMonths = compounding.periodMonths();
        int periods = months / periodMonths;
        BigDecimal ratePerPeriod = annualPercent.divide(BigDecimal.valueOf(100L * compounding.perYear()), MC);
        BigDecimal balance = principal.setScale(2, RoundingMode.HALF_UP);
        BigDecimal zero = BigDecimal.ZERO.setScale(2);
        List<PlannerRow> rows = new ArrayList<>();
        for (int p = 1; p <= periods; p++) {
            BigDecimal interest = balance.multiply(ratePerPeriod, MC).setScale(2, RoundingMode.HALF_UP);
            balance = balance.add(interest);
            rows.add(new PlannerRow(p * periodMonths, zero, interest, zero, balance));
        }
        return rows;
    }

    // ---------- Totals ----------

    public static BigDecimal sumInterest(List<PlannerRow> rows) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (PlannerRow row : rows) {
            total = total.add(row.getInterest());
        }
        return total;
    }

    public static BigDecimal sumAmount(List<PlannerRow> rows) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (PlannerRow row : rows) {
            total = total.add(row.getAmount());
        }
        return total;
    }
}