package com.chipin.chipin.service;

import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.ExpenseRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Same payer, same amount, same day, in the same group.
@Component
public class DuplicateExpenseRule implements AnomalyRule {

    public static final String NAME = "DUPLICATE_EXPENSE";

    private final ExpenseRepository expenses;

    public DuplicateExpenseRule(ExpenseRepository expenses) {
        this.expenses = expenses;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.EXPENSE; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<Expense> found = expenses.findById(context.recordId());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Expense e = found.get();
        if (e.getPaidByUserId() == null || e.getCreatedAt() == null) {
            return Optional.empty();
        }
        LocalDate day = e.getCreatedAt().toLocalDate();
        long others = expenses.findByGroupId(e.getGroupId()).stream()
                .filter(o -> !o.getId().equals(e.getId()))
                .filter(o -> e.getPaidByUserId().equals(o.getPaidByUserId()))
                .filter(o -> Double.compare(o.getTotalAmount(), e.getTotalAmount()) == 0)
                .filter(o -> o.getCreatedAt() != null && o.getCreatedAt().toLocalDate().equals(day))
                .count();
        if (others <= threshold.longValue()) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Found %d expenses with the same payer, amount and day (the limit is %s other matching expenses).",
                others + 1, AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(e.getPaidByUserId(),
                List.of(e.getPaidByUserId()), reason));
    }
}