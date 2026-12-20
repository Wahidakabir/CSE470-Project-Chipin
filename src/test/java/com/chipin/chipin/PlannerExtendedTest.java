package com.chipin.chipin;

import com.chipin.chipin.dto.PlannerComparison;
import com.chipin.chipin.dto.PlannerResult;
import com.chipin.chipin.dto.PlannerRow;
import com.chipin.chipin.model.PlannerScenario;
import com.chipin.chipin.model.PlannerScenario.Compounding;
import com.chipin.chipin.model.PlannerScenario.RateMode;
import com.chipin.chipin.model.PlannerScenario.Type;
import com.chipin.chipin.repository.PlannerScenarioRepository;
import com.chipin.chipin.service.PlannerCalculator;
import com.chipin.chipin.service.PlannerService;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlannerExtendedTest {

    private final PlannerService service =
            new PlannerService(InMemoryRepository.create(PlannerScenarioRepository.class));

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    // ---------- extra payment ----------

    @Test
    void extraPaymentEndsTheLoanSoonerAndSavesInterest() {
        List<PlannerRow> normal = PlannerCalculator.loanSchedule(bd("100000"), bd("12"), 24);
        List<PlannerRow> extra = PlannerCalculator.loanScheduleWithExtra(bd("100000"), bd("12"), 24, bd("2000"));

        assertTrue(extra.size() < normal.size());
        assertEquals(0, extra.get(extra.size() - 1).getBalance().signum());
        assertTrue(PlannerCalculator.sumInterest(extra).compareTo(PlannerCalculator.sumInterest(normal)) < 0);
    }

    @Test
    void zeroExtraPaymentGivesTheNormalSchedule() {
        List<PlannerRow> normal = PlannerCalculator.loanSchedule(bd("100000"), bd("12"), 24);
        List<PlannerRow> zero = PlannerCalculator.loanScheduleWithExtra(bd("100000"), bd("12"), 24, bd("0"));

        assertEquals(normal.size(), zero.size());
        assertEquals(PlannerCalculator.sumInterest(normal), PlannerCalculator.sumInterest(zero));
    }

    @Test
    void theResultReportsMonthsAndInterestSaved() {
        PlannerScenario s = service.create("Afifa", "Fast loan", Type.LOAN, bd("100000"), bd("12"), 24,
                RateMode.REDUCING, bd("2000"), Compounding.MONTHLY);
        PlannerResult r = service.resultFor(s.getId(), "Afifa");

        assertNotNull(r.getMonthsSaved());
        assertTrue(r.getMonthsSaved() > 0);
        assertTrue(r.getInterestSaved().signum() > 0);
    }

    // ---------- flat rate ----------

    @Test
    void flatLoanChargesInterestOnTheFullAmount() {
        // 100,000 at 12% flat for 2 years: interest 24,000, payment 124,000 / 24 = 5,166.67
        assertEquals(bd("24000.00"), PlannerCalculator.flatInterestTotal(bd("100000"), bd("12"), 24));
        assertEquals(bd("5166.67"), PlannerCalculator.flatPayment(bd("100000"), bd("12"), 24));

        List<PlannerRow> rows = PlannerCalculator.flatSchedule(bd("100000"), bd("12"), 24);
        assertEquals(24, rows.size());
        assertEquals(bd("124000.00"), PlannerCalculator.sumAmount(rows));
        assertEquals(0, rows.get(23).getBalance().signum());
    }

    @Test
    void aFlatQuoteHidesAHigherRealYearlyRate() {
        BigDecimal real = PlannerCalculator.effectiveAnnualPercent(bd("100000"), bd("124000"), 24);
        assertTrue(real.compareTo(bd("20")) > 0 && real.compareTo(bd("23")) < 0, "real rate was " + real);
    }

    @Test
    void extraPaymentOnAFlatLoanIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "Bad", Type.LOAN,
                bd("1000"), bd("10"), 12, RateMode.FLAT, bd("50"), Compounding.MONTHLY));
    }

    @Test
    void extraPaymentLargerThanTheLoanIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "Bad", Type.LOAN,
                bd("1000"), bd("10"), 12, RateMode.REDUCING, bd("1001"), Compounding.MONTHLY));
    }

    // ---------- savings goal ----------

    @Test
    void goalWithNoInterestIsTargetDividedByMonths() {
        assertEquals(bd("1000.00"), PlannerCalculator.goalDeposit(bd("12000"), bd("0"), 12));
    }

    @Test
    void goalDepositReachesTheTargetWithoutOvershootingMuch() {
        BigDecimal deposit = PlannerCalculator.goalDeposit(bd("100000"), bd("6"), 36);
        List<PlannerRow> rows = PlannerCalculator.savingsSchedule(deposit, bd("6"), 36);
        BigDecimal end = rows.get(35).getBalance();

        assertTrue(end.compareTo(bd("100000")) >= 0, "ended at " + end);
        assertTrue(end.subtract(bd("100000")).compareTo(bd("2")) < 0, "ended at " + end);
    }

    // ---------- fixed deposit ----------

    @Test
    void yearlyCompoundingGivesTheKnownMaturityAmount() {
        // 10,000 at 12% for 2 years, added yearly: 10,000 x 1.12 x 1.12 = 12,544.00
        List<PlannerRow> rows = PlannerCalculator.fixedDepositSchedule(
                bd("10000"), bd("12"), 24, Compounding.YEARLY);
        assertEquals(2, rows.size());
        assertEquals(bd("12544.00"), rows.get(1).getBalance());
    }

    @Test
    void quarterlyCompoundingGivesTheKnownMaturityAmount() {
        // 10,000 at 12% for 1 year, added every 3 months: 10,000 x 1.03^4 = 11,255.09
        List<PlannerRow> rows = PlannerCalculator.fixedDepositSchedule(
                bd("10000"), bd("12"), 12, Compounding.QUARTERLY);
        assertEquals(4, rows.size());
        assertEquals(bd("11255.09"), rows.get(3).getBalance());
    }

    @Test
    void aTermThatDoesNotFitTheCompoundingPeriodIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "Bad", Type.FIXED_DEPOSIT,
                bd("10000"), bd("8"), 18, RateMode.REDUCING, BigDecimal.ZERO, Compounding.YEARLY));
    }

    // ---------- copy, csv, compare ----------

    @Test
    void copyMakesAnActiveCopyForTheOwnerOnly() {
        PlannerScenario s = service.create("Afifa", "Laptop", Type.LOAN, bd("1000"), bd("10"), 12);
        PlannerScenario c = service.copy(s.getId(), "Afifa");

        assertEquals("Copy of Laptop", c.getName());
        assertNotEquals(s.getId(), c.getId());
        assertEquals(2, service.listFor("Afifa").size());
        assertThrows(SecurityException.class, () -> service.copy(s.getId(), "Sayma"));
    }

    @Test
    void csvHasAHeaderAndOneLinePerMonth() {
        PlannerScenario s = service.create("Afifa", "Laptop", Type.LOAN, bd("1000"), bd("10"), 12);
        String[] lines = service.csvFor(s.getId(), "Afifa").split("\n");

        assertTrue(lines[0].startsWith("Scenario,"));
        assertEquals(3 + 12, lines.length);
        assertThrows(SecurityException.class, () -> service.csvFor(s.getId(), "Sayma"));
    }

    @Test
    void aNameThatLooksLikeAFormulaIsDefusedInTheCsv() {
        PlannerScenario s = service.create("Afifa", "=SUM(A1)", Type.SAVINGS, bd("100"), bd("5"), 6);
        assertTrue(service.csvFor(s.getId(), "Afifa").startsWith("Scenario,'=SUM(A1)"));
    }

    @Test
    void twoGoalsAreComparedByTheMonthlyDepositNeeded() {
        PlannerScenario longer = service.create("Afifa", "Slow", Type.GOAL, bd("60000"), bd("5"), 36);
        PlannerScenario shorter = service.create("Afifa", "Fast", Type.GOAL, bd("60000"), bd("5"), 12);
        PlannerComparison c = service.compare(longer.getId(), shorter.getId(), "Afifa");

        assertTrue(c.getVerdict().startsWith("Slow"));
    }

    @Test
    void differentTypesStillCannotBeCompared() {
        PlannerScenario goal = service.create("Afifa", "G", Type.GOAL, bd("1000"), bd("5"), 12);
        PlannerScenario fd = service.create("Afifa", "F", Type.FIXED_DEPOSIT, bd("1000"), bd("5"), 12);
        assertThrows(IllegalArgumentException.class, () -> service.compare(goal.getId(), fd.getId(), "Afifa"));
    }
}