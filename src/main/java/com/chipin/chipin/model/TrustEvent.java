package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// One change to a trust score. Rows are never edited or deleted. A mistake is corrected
// by adding a REVERSAL row that points back at the original.
@Entity
@Table(name = "trust_events", indexes = @Index(name = "idx_trust_events_user", columnList = "user_id"))
public class TrustEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "group_id", nullable = false)
    private String groupId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private TrustEventType eventType;

    @Column(name = "points", nullable = false)
    private int points;

    @Column(name = "reason", nullable = false, length = 300)
    private String reason;

    @Column(name = "source_type", nullable = false, length = 60)
    private String sourceType;

    @Column(name = "source_id", nullable = false)
    private Long sourceId;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 200)
    private String idempotencyKey;

    @Column(name = "reverses_event_id")
    private Long reversesEventId;

    @Column(name = "raw_total_after", nullable = false)
    private int rawTotalAfter;

    @Column(name = "score_after", nullable = false)
    private int scoreAfter;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public TrustEvent() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
    public TrustEventType getEventType() { return eventType; }
    public void setEventType(TrustEventType eventType) { this.eventType = eventType; }
    public int getPoints() { return points; }
    public void setPoints(int points) { this.points = points; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getSourceType() { return sourceType; }
    public void setSourceType(String sourceType) { this.sourceType = sourceType; }
    public Long getSourceId() { return sourceId; }
    public void setSourceId(Long sourceId) { this.sourceId = sourceId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public Long getReversesEventId() { return reversesEventId; }
    public void setReversesEventId(Long reversesEventId) { this.reversesEventId = reversesEventId; }
    public int getRawTotalAfter() { return rawTotalAfter; }
    public void setRawTotalAfter(int rawTotalAfter) { this.rawTotalAfter = rawTotalAfter; }
    public int getScoreAfter() { return scoreAfter; }
    public void setScoreAfter(int scoreAfter) { this.scoreAfter = scoreAfter; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}