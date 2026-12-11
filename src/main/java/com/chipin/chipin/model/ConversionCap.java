package com.chipin.chipin.model;

import jakarta.persistence.*;

// Credits a member may convert per day and per month, for one trust level. Changed by an admin only.
@Entity
@Table(name = "conversion_caps")
public class ConversionCap {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tier", nullable = false, length = 20)
    private String tier;   // NEW, TRUSTED or HIGH_TRUST (same names as TrustLevel)

    @Column(name = "daily_credits", nullable = false)
    private int dailyCredits;

    @Column(name = "monthly_credits", nullable = false)
    private int monthlyCredits;

    public ConversionCap() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTier() { return tier; }
    public void setTier(String tier) { this.tier = tier; }
    public int getDailyCredits() { return dailyCredits; }
    public void setDailyCredits(int dailyCredits) { this.dailyCredits = dailyCredits; }
    public int getMonthlyCredits() { return monthlyCredits; }
    public void setMonthlyCredits(int monthlyCredits) { this.monthlyCredits = monthlyCredits; }
}