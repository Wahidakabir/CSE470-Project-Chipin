package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// One loan, savings plan, savings goal or fixed deposit a member typed in. Only used for calculation.
@Entity
@Table(name = "planner_scenarios")
public class PlannerScenario {

    public enum Type { LOAN, SAVINGS, GOAL, FIXED_DEPOSIT }
    public enum Status { ACTIVE, ARCHIVED }
    public enum RateMode { REDUCING, FLAT }

    // How often a fixed deposit adds interest to itself.
    public enum Compounding {
        MONTHLY(12), QUARTERLY(4), YEARLY(1);

        private final int perYear;
        Compounding(int perYear) { this.perYear = perYear; }
        public int perYear() { return perYear; }
        public int periodMonths() { return 12 / perYear; }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_user_id", nullable = false)
    private String ownerUserId;

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private Type type;

    // Loan: amount borrowed. Savings: monthly deposit. Goal: target amount. Fixed deposit: lump sum.
    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "annual_rate_percent", nullable = false, precision = 7, scale = 2)
    private BigDecimal annualRatePercent;

    @Column(name = "months", nullable = false)
    private int months;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    // The three columns below are nullable so rows saved before this extension still load.
    @Enumerated(EnumType.STRING)
    @Column(name = "rate_mode", length = 20)
    private RateMode rateMode;

    @Column(name = "extra_payment", precision = 14, scale = 2)
    private BigDecimal extraPayment;

    @Enumerated(EnumType.STRING)
    @Column(name = "compounding", length = 20)
    private Compounding compounding;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public PlannerScenario() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(String ownerUserId) { this.ownerUserId = ownerUserId; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Type getType() { return type; }
    public void setType(Type type) { this.type = type; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BigDecimal getAnnualRatePercent() { return annualRatePercent; }
    public void setAnnualRatePercent(BigDecimal annualRatePercent) { this.annualRatePercent = annualRatePercent; }
    public int getMonths() { return months; }
    public void setMonths(int months) { this.months = months; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public RateMode getRateMode() { return rateMode == null ? RateMode.REDUCING : rateMode; }
    public void setRateMode(RateMode rateMode) { this.rateMode = rateMode; }
    public BigDecimal getExtraPayment() { return extraPayment == null ? BigDecimal.ZERO.setScale(2) : extraPayment; }
    public void setExtraPayment(BigDecimal extraPayment) { this.extraPayment = extraPayment; }
    public Compounding getCompounding() { return compounding == null ? Compounding.MONTHLY : compounding; }
    public void setCompounding(Compounding compounding) { this.compounding = compounding; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}