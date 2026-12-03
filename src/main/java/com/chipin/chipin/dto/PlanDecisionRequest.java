package com.chipin.chipin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class PlanDecisionRequest {

    @NotBlank(message = "Reviewer username is required.")
    private String reviewerId;

    @Size(max = 255, message = "Decision note cannot exceed 255 characters.")
    private String decisionNote;

    public PlanDecisionRequest() {}

    public String getReviewerId() { return reviewerId; }
    public void setReviewerId(String reviewerId) { this.reviewerId = reviewerId; }

    public String getDecisionNote() { return decisionNote; }
    public void setDecisionNote(String decisionNote) { this.decisionNote = decisionNote; }
}
