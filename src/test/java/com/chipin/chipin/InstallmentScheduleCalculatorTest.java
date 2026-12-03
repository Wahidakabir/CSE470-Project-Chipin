package com.chipin.chipin;

import com.chipin.chipin.model.InstallmentFrequency;
import com.chipin.chipin.model.InstallmentItemStatus;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentScheduleItem;
import com.chipin.chipin.service.InstallmentScheduleCalculator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InstallmentScheduleCalculatorTest {

    @Test
    void exactDivision_generatesEqualMonthlyInstallments() {
        InstallmentPlan plan = new InstallmentPlan();
        LocalDate start = LocalDate.of(2027, 1, 15);

        List<InstallmentScheduleItem> items = InstallmentScheduleCalculator.generateSchedule(
                plan,
                new BigDecimal("3000.00"),
                new BigDecimal("1000.00"),
                InstallmentFrequency.MONTHLY,
                start
        );

        assertEquals(3, items.size());
        assertEquals(new BigDecimal("1000.00"), items.get(0).getScheduledAmount());
        assertEquals(new BigDecimal("1000.00"), items.get(1).getScheduledAmount());
        assertEquals(new BigDecimal("1000.00"), items.get(2).getScheduledAmount());
        assertEquals(LocalDate.of(2027, 1, 15), items.get(0).getDueDate());
        assertEquals(LocalDate.of(2027, 2, 15), items.get(1).getDueDate());
        assertEquals(LocalDate.of(2027, 3, 15), items.get(2).getDueDate());
        items.forEach(i -> assertEquals(InstallmentItemStatus.PENDING, i.getStatus()));
    }

    @Test
    void remainderCalculation_putsExactRemainderInFinalInstallment() {
        InstallmentPlan plan = new InstallmentPlan();
        LocalDate start = LocalDate.of(2027, 2, 1);

        List<InstallmentScheduleItem> items = InstallmentScheduleCalculator.generateSchedule(
                plan,
                new BigDecimal("3000.00"),
                new BigDecimal("1100.00"),
                InstallmentFrequency.WEEKLY,
                start
        );

        assertEquals(3, items.size());
        assertEquals(new BigDecimal("1100.00"), items.get(0).getScheduledAmount());
        assertEquals(new BigDecimal("1100.00"), items.get(1).getScheduledAmount());
        assertEquals(new BigDecimal("800.00"), items.get(2).getScheduledAmount());
        assertEquals(LocalDate.of(2027, 2, 1), items.get(0).getDueDate());
        assertEquals(LocalDate.of(2027, 2, 8), items.get(1).getDueDate());
        assertEquals(LocalDate.of(2027, 2, 15), items.get(2).getDueDate());

        BigDecimal sum = items.stream()
                .map(InstallmentScheduleItem::getScheduledAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("3000.00"), sum);
    }

    @Test
    void fractionalRemainder_sumsWithoutRoundingDrift() {
        InstallmentPlan plan = new InstallmentPlan();
        List<InstallmentScheduleItem> items = InstallmentScheduleCalculator.generateSchedule(
                plan,
                new BigDecimal("100.00"),
                new BigDecimal("33.34"),
                InstallmentFrequency.MONTHLY,
                LocalDate.of(2027, 3, 1)
        );

        assertEquals(3, items.size());
        assertEquals(new BigDecimal("33.34"), items.get(0).getScheduledAmount());
        assertEquals(new BigDecimal("33.34"), items.get(1).getScheduledAmount());
        assertEquals(new BigDecimal("33.32"), items.get(2).getScheduledAmount());

        BigDecimal sum = items.stream()
                .map(InstallmentScheduleItem::getScheduledAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("100.00"), sum);
    }

    @Test
    void installmentExceedingTotal_rejected() {
        assertThrows(IllegalArgumentException.class, () ->
                InstallmentScheduleCalculator.generateSchedule(
                        new InstallmentPlan(),
                        new BigDecimal("500.00"),
                        new BigDecimal("600.00"),
                        InstallmentFrequency.MONTHLY,
                        LocalDate.now().plusDays(7)
                )
        );
    }
}
