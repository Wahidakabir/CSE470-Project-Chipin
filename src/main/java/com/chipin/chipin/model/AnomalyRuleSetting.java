package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// A threshold for one rule. Changing a threshold adds a new row with a later effective_from,
// so the old rows (and the flags that used them) are never edited.
@Entity
@Table(name = "anomaly_rule_settings",
        uniqueConstraints = @UniqueConstraint(name = "uk_anomaly_setting_rule_from",
                columnNames = {"rule_name", "effective_from"}))
public class AnomalyRuleSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rule_name", nullable = false, length = 60)
    private String ruleName;

    @Column(name = "threshold_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal thresholdValue;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "effective_from", nullable = false)
    private LocalDateTime effectiveFrom;

    @Column(name = "description", length = 255)
    private String description;

    public AnomalyRuleSetting() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRuleName() { return ruleName; }
    public void setRuleName(String ruleName) { this.ruleName = ruleName; }
    public BigDecimal getThresholdValue() { return thresholdValue; }
    public void setThresholdValue(BigDecimal thresholdValue) { this.thresholdValue = thresholdValue; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public LocalDateTime getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDateTime effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}