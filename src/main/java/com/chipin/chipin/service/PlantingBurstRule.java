package com.chipin.chipin.service;

import com.chipin.chipin.model.PlantingBatch;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.PlantingBatchRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Flags the planting batch that makes a member exceed the allowed number of batches within 10 minutes.
// Only the batch that crosses the limit is flagged, so one burst produces one flag.
@Component
public class PlantingBurstRule implements AnomalyRule {

    public static final String NAME = "PLANTING_BURST";
    static final int WINDOW_MINUTES = 10;

    private final PlantingBatchRepository batches;

    public PlantingBurstRule(PlantingBatchRepository batches) {
        this.batches = batches;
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
        LocalDateTime windowStart = batch.getPlantedAt().minusMinutes(WINDOW_MINUTES);

        // Batches by this member in the window, up to and including this one, in order.
        List<PlantingBatch> window = batches.findByUserId(batch.getUserId()).stream()
                .filter(o -> o.getPlantedAt() != null
                        && !o.getPlantedAt().isBefore(windowStart)
                        && !o.getPlantedAt().isAfter(batch.getPlantedAt()))
                .sorted(Comparator.comparing(PlantingBatch::getPlantedAt)
                        .thenComparing(PlantingBatch::getId))
                .toList();

        int position = 0;
        for (int i = 0; i < window.size(); i++) {
            if (window.get(i).getId().equals(batch.getId())) {
                position = i + 1;
                break;
            }
        }
        // Flag only the batch that takes the count above the limit.
        if (position != threshold.intValue() + 1) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "Found %d planting batches within %d minutes (the limit is %s).",
                position, WINDOW_MINUTES, AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(batch.getUserId(),
                List.of(batch.getUserId()), reason));
    }
}