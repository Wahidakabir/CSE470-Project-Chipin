package com.chipin.chipin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class AdminReviewRequest {

    @NotBlank(message = "Administrator username is required.")
    private String adminId;

    @NotBlank(message = "Review decision is required.")
    @Pattern(regexp = "(?i)CONFIRM|REJECT", message = "Decision must be either CONFIRM or REJECT.")
    private String decision;

    @NotBlank(message = "Administrator note is required.")
    @Size(max = 255, message = "Administrator note cannot exceed 255 characters.")
    private String adminNote;

    public AdminReviewRequest() {}

    public AdminReviewRequest(String adminId, String decision, String adminNote) {
        this.adminId = adminId;
        this.decision = decision;
        this.adminNote = adminNote;
    }

    public String getAdminId() { return adminId; }
    public void setAdminId(String adminId) { this.adminId = adminId; }

    public String getDecision() { return decision; }
    public void setDecision(String decision) { this.decision = decision; }

    public String getAdminNote() { return adminNote; }
    public void setAdminNote(String adminNote) { this.adminNote = adminNote; }
}
