package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

// One suspicious record found by one rule. Rows are never deleted. The unique key means
// the same rule can flag the same record only once, even after the flag is dismissed.
@Entity
@Table(name = "anomaly_flags",
        uniqueConstraints = @UniqueConstraint(name = "uk_anomaly_flag_rule_record",
                columnNames = {"rule_name", "record_type", "record_id"}))
public class AnomalyFlag {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rule_name", nullable = false, length = 60)
    private String ruleName;

    @Enumerated(EnumType.STRING)
    @Column(name = "record_type", nullable = false, length = 40)
    private RecordType recordType;

    @Column(name = "record_id", nullable = false)
    private Long recordId;

    @Column(name = "group_id", nullable = false)
    private String groupId;

    // The member a confirmed flag counts against (the trust event goes to this member).
    @Column(name = "subject_user_id", nullable = false)
    private String subjectUserId;

    @Column(name = "user_ids", length = 200)
    private String userIds;

    @Column(name = "reason", nullable = false, length = 255)
    private String reason;

    @Column(name = "threshold_used", precision = 12, scale = 2)
    private BigDecimal thresholdUsed;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AnomalyStatus status;

    @Column(name = "reviewed_by", length = 60)
    private String reviewedBy;

    @Column(name = "review_note", length = 255)
    private String reviewNote;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    public AnomalyFlag() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRuleName() { return ruleName; }
    public void setRuleName(String ruleName) { this.ruleName = ruleName; }
    public RecordType getRecordType() { return recordType; }
    public void setRecordType(RecordType recordType) { this.recordType = recordType; }
    public Long getRecordId() { return recordId; }
    public void setRecordId(Long recordId) { this.recordId = recordId; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
    public String getSubjectUserId() { return subjectUserId; }
    public void setSubjectUserId(String subjectUserId) { this.subjectUserId = subjectUserId; }
    public String getUserIds() { return userIds; }
    public void setUserIds(String userIds) { this.userIds = userIds; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public BigDecimal getThresholdUsed() { return thresholdUsed; }
    public void setThresholdUsed(BigDecimal thresholdUsed) { this.thresholdUsed = thresholdUsed; }
    public AnomalyStatus getStatus() { return status; }
    public void setStatus(AnomalyStatus status) { this.status = status; }
    public String getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(String reviewedBy) { this.reviewedBy = reviewedBy; }
    public String getReviewNote() { return reviewNote; }
    public void setReviewNote(String reviewNote) { this.reviewNote = reviewNote; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
    public void setDecidedAt(LocalDateTime decidedAt) { this.decidedAt = decidedAt; }
}