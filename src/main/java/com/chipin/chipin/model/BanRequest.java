package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// A request to ban a member. It needs a confirmed flag and a second member's approval.
@Entity
@Table(name = "ban_requests")
public class BanRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "requested_by", nullable = false)
    private String requestedBy;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "linked_flag_id", nullable = false)
    private Long linkedFlagId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private BanRequestStatus status;

    @Column(name = "approved_by", length = 60)
    private String approvedBy;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    public BanRequest() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getRequestedBy() { return requestedBy; }
    public void setRequestedBy(String requestedBy) { this.requestedBy = requestedBy; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Long getLinkedFlagId() { return linkedFlagId; }
    public void setLinkedFlagId(Long linkedFlagId) { this.linkedFlagId = linkedFlagId; }
    public BanRequestStatus getStatus() { return status; }
    public void setStatus(BanRequestStatus status) { this.status = status; }
    public String getApprovedBy() { return approvedBy; }
    public void setApprovedBy(String approvedBy) { this.approvedBy = approvedBy; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }
}