package com.chipin.chipin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class DisputeVerificationRequest {

    @NotBlank(message = "Debtor username is required.")
    private String debtorId;

    @NotBlank(message = "Dispute reason is required.")
    @Size(max = 255, message = "Dispute reason cannot exceed 255 characters.")
    private String disputeReason;

    public DisputeVerificationRequest() {}

    public DisputeVerificationRequest(String debtorId, String disputeReason) {
        this.debtorId = debtorId;
        this.disputeReason = disputeReason;
    }

    public String getDebtorId() { return debtorId; }
    public void setDebtorId(String debtorId) { this.debtorId = debtorId; }

    public String getDisputeReason() { return disputeReason; }
    public void setDisputeReason(String disputeReason) { this.disputeReason = disputeReason; }
}
