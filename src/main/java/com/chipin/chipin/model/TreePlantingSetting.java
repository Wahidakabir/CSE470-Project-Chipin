package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// One value for one setting. A change adds a new row, so old rows and the rewards they produced never change.
@Entity
@Table(name = "tree_planting_settings")
public class TreePlantingSetting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "setting_key", nullable = false, length = 60)
    private String settingKey;

    @Column(name = "setting_value", precision = 12, scale = 2, nullable = false)
    private BigDecimal settingValue;

    @Column(name = "effective_from", nullable = false)
    private LocalDateTime effectiveFrom;

    public TreePlantingSetting() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSettingKey() { return settingKey; }
    public void setSettingKey(String settingKey) { this.settingKey = settingKey; }
    public BigDecimal getSettingValue() { return settingValue; }
    public void setSettingValue(BigDecimal settingValue) { this.settingValue = settingValue; }
    public LocalDateTime getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDateTime effectiveFrom) { this.effectiveFrom = effectiveFrom; }
}