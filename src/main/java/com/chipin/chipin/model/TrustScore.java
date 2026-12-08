package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// One row per member. rawTotal is the starting score plus every event's points.
// It is NOT clamped. The score shown to people is TrustPolicy.clamp(rawTotal).
@Entity
@Table(name = "trust_scores",
        uniqueConstraints = @UniqueConstraint(name = "uk_trust_score_user", columnNames = {"user_id"}))
public class TrustScore {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "group_id", nullable = false)
    private String groupId;

    @Column(name = "raw_total", nullable = false)
    private int rawTotal;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public TrustScore() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
    public int getRawTotal() { return rawTotal; }
    public void setRawTotal(int rawTotal) { this.rawTotal = rawTotal; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}