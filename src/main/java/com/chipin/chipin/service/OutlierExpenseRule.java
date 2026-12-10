package com.chipin.chipin.service;

import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.ExpenseRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// A bill much larger than the group's typical bill. Groups with fewer than 5 expenses are ignored.
@Component
public class OutlierExpenseRule implements AnomalyRule {

    public static final String NAME = "OUTLIER_EXPENSE";
    private static final int MIN_EXPENSES = 5;

    private final ExpenseRepository expenses;

    public OutlierExpenseRule(ExpenseRepository expenses) {
        this.expenses = expenses;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.EXPENSE; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<Expense> found = expenses.findById(context.recordId());
        if (found.isEmpty() || found.get().getPaidByUserId() == null) {
            return Optional.empty();
        }
        Expense e = found.get();
        List<Expense> group = expenses.findByGroupId(e.getGroupId());
        if (group.size() < MIN_EXPENSES) {
            return Optional.empty();
        }
        List<Double> amounts = new ArrayList<>();
        for (Expense o : group) {
            amounts.add(o.getTotalAmount());
        }
        double typical = median(amounts);
        if (typical <= 0 || e.getTotalAmount() <= threshold.doubleValue() * typical) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "This bill is ৳%.2f, more than %s times the group's typical bill of ৳%.2f (the limit is %s times).",
                e.getTotalAmount(), AnomalyRule.number(threshold), typical, AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(e.getPaidByUserId(),
                List.of(e.getPaidByUserId()), reason));
    }

    static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2.0;
    }
}