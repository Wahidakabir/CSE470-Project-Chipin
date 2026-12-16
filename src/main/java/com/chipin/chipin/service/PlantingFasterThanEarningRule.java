package com.chipin.chipin.service;

import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.model.PlantingBatch;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.repository.PlantingBatchRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Flags a planting batch that spends more credits than the member earned in the 24 hours before it.
// The threshold is the allowed ratio of credits spent to credits earned. 1 means no more than was earned.
@Component
public class PlantingFasterThanEarningRule implements AnomalyRule {

    public static final String NAME = "PLANTING_FASTER_THAN_EARNING";
    static final int WINDOW_HOURS = 24;

    private final PlantingBatchRepository batches;
    private final CreditTransactionRepository credits;

    public PlantingFasterThanEarningRule(PlantingBatchRepository batches,
                                         CreditTransactionRepository credits) {
        this.batches = batches;
        this.credits = credits;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.PLANTING_BATCH; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<PlantingBatch> found = batches.findById(context.recordId());
        if (found.isEmpty() || found.get().getPlantedAt() == null) {
            return Optional.empty();
        }
        PlantingBatch batch = found.get();
        LocalDateTime windowStart = batch.getPlantedAt().minusHours(WINDOW_HOURS);

        // Earned credits are the positive ledger rows in the window. Spending rows are negative and are ignored.
        List<CreditTransaction> rows = credits.findByUserIdOrderByIdDesc(batch.getUserId());
        BigDecimal earned = BigDecimal.ZERO;
        for (CreditTransaction t : rows) {
            if (t.getAmount() != null && t.getAmount().signum() > 0
                    && t.getCreatedAt() != null
                    && !t.getCreatedAt().isBefore(windowStart)
                    && !t.getCreatedAt().isAfter(batch.getPlantedAt())) {
                earned = earned.add(t.getAmount());
            }
        }

        BigDecimal spent = BigDecimal.valueOf(batch.getCreditsSpent());
        if (spent.compareTo(earned.multiply(threshold)) <= 0) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Planted for %d credits but earned only %s in the last %d hours (the limit ratio is %s).",
                batch.getCreditsSpent(), AnomalyRule.number(earned), WINDOW_HOURS,
                AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(batch.getUserId(),
                List.of(batch.getUserId()), reason));
    }
}