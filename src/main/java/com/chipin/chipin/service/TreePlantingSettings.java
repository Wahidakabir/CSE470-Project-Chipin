package com.chipin.chipin.service;

import com.chipin.chipin.model.TreePlantingSetting;
import com.chipin.chipin.repository.TreePlantingSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

// Reads and changes the tree planting rules. Changes add a row, so earlier rules stay on record.
@Service
public class TreePlantingSettings {

    public static final String CREDITS_PER_TREE = "CREDITS_PER_TREE";
    public static final String WEEKLY_WINNER_TRUST_REWARD = "WEEKLY_WINNER_TRUST_REWARD";
    public static final String MAX_TREES_PER_MEMBER_PER_WEEK = "MAX_TREES_PER_MEMBER_PER_WEEK";

    // Used when no row has been saved yet, so the feature works on an empty database.
    private static final Map<String, BigDecimal> DEFAULTS = Map.of(
            CREDITS_PER_TREE, new BigDecimal("10"),
            WEEKLY_WINNER_TRUST_REWARD, new BigDecimal("5"),
            MAX_TREES_PER_MEMBER_PER_WEEK, new BigDecimal("20"));

    private final TreePlantingSettingRepository repository;

    public TreePlantingSettings(TreePlantingSettingRepository repository) {
        this.repository = repository;
    }

    // The value in force right now: the newest row that has already taken effect.
    public BigDecimal current(String key) {
        return valueAt(key, LocalDateTime.now());
    }

    public int currentInt(String key) {
        return current(key).intValueExact();
    }

    public BigDecimal valueAt(String key, LocalDateTime when) {
        requireKnown(key);
        List<TreePlantingSetting> rows = repository.findBySettingKey(key);
        return rows.stream()
                .filter(r -> !r.getEffectiveFrom().isAfter(when))
                .max(Comparator.comparing(TreePlantingSetting::getEffectiveFrom))
                .map(TreePlantingSetting::getSettingValue)
                .orElse(DEFAULTS.get(key));
    }

    // Saves a new value that takes effect now. The old rows are kept.
    @Transactional
    public void change(String key, int newValue) {
        requireKnown(key);
        int min = 1;
        int max = key.equals(CREDITS_PER_TREE) ? 1000
                : key.equals(WEEKLY_WINNER_TRUST_REWARD) ? 20 : 500;
        if (newValue < min || newValue > max) {
            throw new IllegalArgumentException(key + " must be between " + min + " and " + max + ".");
        }
        TreePlantingSetting row = new TreePlantingSetting();
        row.setSettingKey(key);
        row.setSettingValue(BigDecimal.valueOf(newValue));
        row.setEffectiveFrom(LocalDateTime.now());
        repository.save(row);
    }

    private void requireKnown(String key) {
        if (!DEFAULTS.containsKey(key)) {
            throw new IllegalArgumentException("Unknown tree planting setting: " + key);
        }
    }
}