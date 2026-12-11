package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// A locked offer: rate, fee and BDT amount for 60 seconds. The stored status is OPEN or CONFIRMED.
// "Expired" is decided by the clock, so a failed confirm never has to save an expiry.
@Entity
@Table(name = "conversion_quotes")
public class ConversionQuote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "credits_requested", nullable = false)
    private int creditsRequested;

    @Column(name = "fee_credits", precision = 12, scale = 2, nullable = false)
    private BigDecimal feeCredits;

    @Column(name = "rate_used", precision = 12, scale = 4, nullable = false)
    private BigDecimal rateUsed;

    @Column(name = "bdt_to_receive", precision = 12, scale = 2, nullable = false)
    private BigDecimal bdtToReceive;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private QuoteStatus status;

    public ConversionQuote() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public int getCreditsRequested() { return creditsRequested; }
    public void setCreditsRequested(int creditsRequested) { this.creditsRequested = creditsRequested; }
    public BigDecimal getFeeCredits() { return feeCredits; }
    public void setFeeCredits(BigDecimal feeCredits) { this.feeCredits = feeCredits; }
    public BigDecimal getRateUsed() { return rateUsed; }
    public void setRateUsed(BigDecimal rateUsed) { this.rateUsed = rateUsed; }
    public BigDecimal getBdtToReceive() { return bdtToReceive; }
    public void setBdtToReceive(BigDecimal bdtToReceive) { this.bdtToReceive = bdtToReceive; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
    public QuoteStatus getStatus() { return status; }
    public void setStatus(QuoteStatus status) { this.status = status; }
}