package com.chipin.chipin;

import com.chipin.chipin.dto.PlannerRow;
import com.chipin.chipin.service.PlannerCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlannerCalculatorTest {

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    @Test
    void knownLoanGivesTheCorrectMonthlyPayment() {
        // 100,000 at 12% a year for 24 months is 4,707.35 a month.
        assertEquals(bd("4707.35"), PlannerCalculator.loanPayment(bd("100000"), bd("12"), 24));
    }

    @Test
    void loanBalanceEndsAtExactlyZero() {
        List<PlannerRow> rows = PlannerCalculator.loanSchedule(bd("100000"), bd("12"), 24);
        assertEquals(24, rows.size());
        assertEquals(0, rows.get(23).getBalance().signum());
    }

    @Test
    void totalInterestIsTotalPaidMinusPrincipal() {
        List<PlannerRow> rows = PlannerCalculator.loanSchedule(bd("100000"), bd("12"), 24);
        BigDecimal paid = PlannerCalculator.sumAmount(rows);
        assertEquals(0, paid.subtract(bd("100000")).compareTo(PlannerCalculator.sumInterest(rows)));
    }

    @Test
    void zeroInterestLoanIsSplitEvenly() {
        assertEquals(bd("100.00"), PlannerCalculator.loanPayment(bd("1200"), bd("0"), 12));
        List<PlannerRow> rows = PlannerCalculator.loanSchedule(bd("1200"), bd("0"), 12);
        assertEquals(0, PlannerCalculator.sumInterest(rows).signum());
        assertEquals(0, rows.get(11).getBalance().signum());
    }

    @Test
    void zeroInterestSavingsIsJustTheDeposits() {
        List<PlannerRow> rows = PlannerCalculator.savingsSchedule(bd("100"), bd("0"), 10);
        assertEquals(bd("1000.00"), rows.get(9).getBalance());
    }

    @Test
    void knownSavingsCaseIsCloseToTheFormula() {
        // 2,000 a month at 6% for 36 months ends near 78,672.
        List<PlannerRow> rows = PlannerCalculator.savingsSchedule(bd("2000"), bd("6"), 36);
        BigDecimal end = rows.get(35).getBalance();
        assertTrue(end.subtract(bd("78672.3")).abs().compareTo(bd("1.00")) < 0, "ended at " + end);
    }
}