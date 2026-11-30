package com.chipin.chipin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RejectVerificationRequest {

    @NotBlank(message = "Reviewer username is required.")
    private String reviewerId;

    @NotBlank(message = "Rejection reason is required.")
    @Size(max = 255, message = "Rejection reason cannot exceed 255 characters.")
    private String rejectionReason;

    public RejectVerificationRequest() {}

    public RejectVerificationRequest(String reviewerId, String rejectionReason) {
        this.reviewerId = reviewerId;
        this.rejectionReason = rejectionReason;
    }

    public String getReviewerId() { return reviewerId; }
    public void setReviewerId(String reviewerId) { this.reviewerId = reviewerId; }

    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
}
