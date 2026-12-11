package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// One completed conversion. Never edited. The rate and amount are stored, so history cannot change.
@Entity
@Table(name = "conversions")
public class Conversion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // Unique: a quote can produce at most one conversion, even if confirmed twice.
    @Column(name = "quote_id", nullable = false, unique = true)
    private Long quoteId;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "credits_spent", nullable = false)
    private int creditsSpent;

    @Column(name = "fee_credits", precision = 12, scale = 2, nullable = false)
    private BigDecimal feeCredits;

    @Column(name = "rate_used", precision = 12, scale = 4, nullable = false)
    private BigDecimal rateUsed;

    @Column(name = "bdt_received", precision = 12, scale = 2, nullable = false)
    private BigDecimal bdtReceived;

    @Column(name = "converted_at", nullable = false)
    private LocalDateTime convertedAt;

    public Conversion() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getQuoteId() { return quoteId; }
    public void setQuoteId(Long quoteId) { this.quoteId = quoteId; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public int getCreditsSpent() { return creditsSpent; }
    public void setCreditsSpent(int creditsSpent) { this.creditsSpent = creditsSpent; }
    public BigDecimal getFeeCredits() { return feeCredits; }
    public void setFeeCredits(BigDecimal feeCredits) { this.feeCredits = feeCredits; }
    public BigDecimal getRateUsed() { return rateUsed; }
    public void setRateUsed(BigDecimal rateUsed) { this.rateUsed = rateUsed; }
    public BigDecimal getBdtReceived() { return bdtReceived; }
    public void setBdtReceived(BigDecimal bdtReceived) { this.bdtReceived = bdtReceived; }
    public LocalDateTime getConvertedAt() { return convertedAt; }
    public void setConvertedAt(LocalDateTime convertedAt) { this.convertedAt = convertedAt; }
}