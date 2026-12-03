package com.chipin.chipin.service;

import com.chipin.chipin.model.InstallmentFrequency;
import com.chipin.chipin.model.InstallmentItemStatus;
import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentScheduleItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure BigDecimal & LocalDate calculator for Feature 13 installment schedule generation.
 * Ensures the generated installments always sum exactly to the authoritative total debt,
 * placing any remainder in the final installment without rounding drift.
 */
public final class InstallmentScheduleCalculator {

    private InstallmentScheduleCalculator() {}

    public static List<InstallmentScheduleItem> generateSchedule(InstallmentPlan plan,
                                                               BigDecimal totalDebt,
                                                               BigDecimal installmentAmount,
                                                               InstallmentFrequency frequency,
                                                               LocalDate firstDueDate) {
        if (totalDebt == null || totalDebt.signum() <= 0) {
            throw new IllegalArgumentException("Total debt must be greater than zero.");
        }
        if (installmentAmount == null || installmentAmount.signum() <= 0) {
            throw new IllegalArgumentException("Installment amount must be greater than zero.");
        }
        if (firstDueDate == null) {
            throw new IllegalArgumentException("First due date is required.");
        }

        BigDecimal total = totalDebt.setScale(2, RoundingMode.HALF_UP);
        BigDecimal standard = installmentAmount.setScale(2, RoundingMode.HALF_UP);
        if (standard.compareTo(total) > 0) {
            throw new IllegalArgumentException("Proposed installment amount cannot exceed the total outstanding debt.");
        }

        InstallmentFrequency effectiveFrequency = (frequency != null) ? frequency : InstallmentFrequency.MONTHLY;

        List<InstallmentScheduleItem> items = new ArrayList<>();
        BigDecimal remaining = total;
        int number = 1;

        while (remaining.signum() > 0) {
            BigDecimal scheduled = remaining.compareTo(standard) >= 0 ? standard : remaining;

            InstallmentScheduleItem item = new InstallmentScheduleItem();
            item.setPlan(plan);
            item.setInstallmentNumber(number);
            item.setDueDate(dueDateForInstallment(firstDueDate, effectiveFrequency, number - 1));
            item.setScheduledAmount(scheduled.setScale(2, RoundingMode.HALF_UP));
            item.setPaidAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            item.setStatus(InstallmentItemStatus.PENDING);
            items.add(item);

            remaining = remaining.subtract(scheduled).setScale(2, RoundingMode.HALF_UP);
            number++;
        }

        return items;
    }

    public static LocalDate defaultFirstDueDate(InstallmentFrequency frequency, LocalDate referenceDate) {
        LocalDate base = referenceDate != null ? referenceDate : LocalDate.now();
        InstallmentFrequency effective = (frequency != null) ? frequency : InstallmentFrequency.MONTHLY;
        return effective == InstallmentFrequency.WEEKLY ? base.plusWeeks(1) : base.plusMonths(1);
    }

    private static LocalDate dueDateForInstallment(LocalDate firstDueDate,
                                                   InstallmentFrequency frequency,
                                                   int offsetIndex) {
        if (frequency == InstallmentFrequency.WEEKLY) {
            return firstDueDate.plusWeeks(offsetIndex);
        }
        return firstDueDate.plusMonths(offsetIndex);
    }
}
