package com.chipin.chipin.dto;

import java.math.BigDecimal;

// One month of a schedule. Loan: amount = payment. Savings: amount = deposit.
public class PlannerRow {
    private final int month;
    private final BigDecimal amount;
    private final BigDecimal interest;
    private final BigDecimal principalPart;
    private final BigDecimal balance;

    public PlannerRow(int month, BigDecimal amount, BigDecimal interest,
                      BigDecimal principalPart, BigDecimal balance) {
        this.month = month;
        this.amount = amount;
        this.interest = interest;
        this.principalPart = principalPart;
        this.balance = balance;
    }

    public int getMonth() { return month; }
    public BigDecimal getAmount() { return amount; }
    public BigDecimal getInterest() { return interest; }
    public BigDecimal getPrincipalPart() { return principalPart; }
    public BigDecimal getBalance() { return balance; }
}