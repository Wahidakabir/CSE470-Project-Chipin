package com.chipin.chipin.service;

import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.CreditTransactionRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// A member earns more green credits in one day than the daily limit. Flags only the
// transaction that crosses the limit, not every later one that day.
@Component
public class CreditCapRule implements AnomalyRule {

    public static final String NAME = "CREDIT_DAILY_CAP";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final CreditTransactionRepository credits;

    public CreditCapRule(CreditTransactionRepository credits) {
        this.credits = credits;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.CREDIT_TRANSACTION; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<CreditTransaction> found = credits.findById(context.recordId());
        if (found.isEmpty()) {
            return Optional.empty();
        }
        CreditTransaction t = found.get();
        if (t.getAmount() == null || t.getAmount().signum() <= 0 || t.getCreatedAt() == null) {
            return Optional.empty();
        }

        LocalDate day = t.getCreatedAt().toLocalDate();
        BigDecimal earlierToday = BigDecimal.ZERO;
        for (CreditTransaction o : credits.findByUserIdOrderByIdDesc(t.getUserId())) {
            if (o.getId() < t.getId()
                    && o.getAmount().signum() > 0
                    && o.getCreatedAt().toLocalDate().equals(day)) {
                earlierToday = earlierToday.add(o.getAmount());
            }
        }
        BigDecimal total = earlierToday.add(t.getAmount());

        // Only the transaction that crosses the limit is flagged.
        if (earlierToday.compareTo(threshold) > 0 || total.compareTo(threshold) <= 0) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Earned %s green credits on %s, more than the daily limit of %s.",
                AnomalyRule.number(total), DAY.format(day), AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(t.getUserId(), List.of(t.getUserId()), reason));
    }
}