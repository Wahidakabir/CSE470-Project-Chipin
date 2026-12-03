package com.chipin.chipin.dto;

import com.chipin.chipin.model.InstallmentFrequency;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

public class RequestInstallmentPlanRequest {

    @NotBlank(message = "Debtor username is required.")
    private String fromUserId;

    @NotBlank(message = "Creditor username is required.")
    private String toUserId;

    // Optional informational input entered by the debtor in the form; server ignores it as authoritative.
    private BigDecimal totalDebtAmount;

    @NotNull(message = "Proposed installment amount is required.")
    @DecimalMin(value = "0.01", message = "Installment amount must be at least ৳0.01.")
    private BigDecimal proposedInstallmentAmount;

    private InstallmentFrequency frequency = InstallmentFrequency.MONTHLY;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate firstDueDate;

    @Size(max = 255, message = "Plan note cannot exceed 255 characters.")
    private String note;

    public RequestInstallmentPlanRequest() {}

    public String getFromUserId() { return fromUserId; }
    public void setFromUserId(String fromUserId) { this.fromUserId = fromUserId; }

    public String getToUserId() { return toUserId; }
    public void setToUserId(String toUserId) { this.toUserId = toUserId; }

    public BigDecimal getTotalDebtAmount() { return totalDebtAmount; }
    public void setTotalDebtAmount(BigDecimal totalDebtAmount) { this.totalDebtAmount = totalDebtAmount; }

    public BigDecimal getProposedInstallmentAmount() { return proposedInstallmentAmount; }
    public void setProposedInstallmentAmount(BigDecimal proposedInstallmentAmount) {
        this.proposedInstallmentAmount = proposedInstallmentAmount;
    }

    public InstallmentFrequency getFrequency() { return frequency; }
    public void setFrequency(InstallmentFrequency frequency) { this.frequency = frequency; }

    public LocalDate getFirstDueDate() { return firstDueDate; }
    public void setFirstDueDate(LocalDate firstDueDate) { this.firstDueDate = firstDueDate; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
