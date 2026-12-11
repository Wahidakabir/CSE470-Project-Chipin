package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// One BDT-per-credit rate. Rows are never edited; the newest row at or before now is the current rate.
@Entity
@Table(name = "conversion_rates")
public class ConversionRate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rate_bdt_per_credit", precision = 12, scale = 4, nullable = false)
    private BigDecimal rateBdtPerCredit;

    @Column(name = "effective_from", nullable = false)
    private LocalDateTime effectiveFrom;

    @Column(name = "set_by", nullable = false, length = 60)
    private String setBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public ConversionRate() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public BigDecimal getRateBdtPerCredit() { return rateBdtPerCredit; }
    public void setRateBdtPerCredit(BigDecimal rateBdtPerCredit) { this.rateBdtPerCredit = rateBdtPerCredit; }
    public LocalDateTime getEffectiveFrom() { return effectiveFrom; }
    public void setEffectiveFrom(LocalDateTime effectiveFrom) { this.effectiveFrom = effectiveFrom; }
    public String getSetBy() { return setBy; }
    public void setSetBy(String setBy) { this.setBy = setBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}