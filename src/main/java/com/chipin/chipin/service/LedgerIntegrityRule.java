package com.chipin.chipin.service;

import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.ExpenseRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// The member shares of a bill do not add up to its total (within the allowed difference).
// Note: an equal split that is rounded per person can differ by a few cents, which may need a higher limit.
@Component
public class LedgerIntegrityRule implements AnomalyRule {

    public static final String NAME = "LEDGER_MISMATCH";

    private final ExpenseRepository expenses;

    public LedgerIntegrityRule(ExpenseRepository expenses) {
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
        if (e.getSplits() == null || e.getSplits().isEmpty() || e.getPaidByUserId() == null) {
            return Optional.empty();
        }
        BigDecimal shares = BigDecimal.ZERO;
        for (Double v : e.getSplits().values()) {
            if (v != null) {
                shares = shares.add(BigDecimal.valueOf(v));
            }
        }
        BigDecimal total = BigDecimal.valueOf(e.getTotalAmount());
        if (shares.subtract(total).abs().compareTo(threshold) <= 0) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "The member shares add up to ৳%.2f, but the bill total is ৳%.2f (the allowed difference is %s).",
                shares, total, AnomalyRule.number(threshold));
        List<String> involved = new ArrayList<>(e.getSplits().keySet());
        if (!involved.contains(e.getPaidByUserId())) {
            involved.add(e.getPaidByUserId());
        }
        return Optional.of(new AnomalyFinding(e.getPaidByUserId(), involved, reason));
    }
}