package com.chipin.chipin.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

public class SubmitVerificationRequest {

    @NotBlank(message = "Debtor username is required.")
    private String fromUserId;

    @NotBlank(message = "Creditor username is required.")
    private String toUserId;

    @NotNull(message = "Payment amount is required.")
    @DecimalMin(value = "0.01", message = "Payment amount must be at least ৳0.01.")
    private BigDecimal amount;

    @NotNull(message = "Payment date is required.")
    @PastOrPresent(message = "Payment date cannot be in the future.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate paymentDate;

    @NotBlank(message = "Payment method is required.")
    private String paymentMethod; // "bKash", "Nagad", "Bank Transfer", "Cash"

    @Size(max = 255, message = "Transaction reference cannot exceed 255 characters.")
    private String transactionReference;

    @Size(max = 255, message = "Notes cannot exceed 255 characters.")
    private String notes;

    public SubmitVerificationRequest() {}

    public String getFromUserId() { return fromUserId; }
    public void setFromUserId(String fromUserId) { this.fromUserId = fromUserId; }

    public String getToUserId() { return toUserId; }
    public void setToUserId(String toUserId) { this.toUserId = toUserId; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public LocalDate getPaymentDate() { return paymentDate; }
    public void setPaymentDate(LocalDate paymentDate) { this.paymentDate = paymentDate; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getTransactionReference() { return transactionReference; }
    public void setTransactionReference(String transactionReference) { this.transactionReference = transactionReference; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
