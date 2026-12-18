package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

// The outcome of one week. The unique key means a week is settled once, even if the job runs twice.
@Entity
@Table(name = "weekly_rewards",
        uniqueConstraints = @UniqueConstraint(name = "uk_weekly_reward_week", columnNames = {"group_id", "week_start"}))
public class WeeklyReward {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "group_id", nullable = false)
    private String groupId;

    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TreeWeekStatus status;

    @Column(name = "winner_user_id", length = 60)
    private String winnerUserId;

    @Column(name = "top_trees", nullable = false)
    private int topTrees;

    // The trust points actually paid. Stored, so a later setting change never alters it.
    @Column(name = "trust_points", nullable = false)
    private int trustPoints;

    @Column(name = "settled_at", nullable = false)
    private LocalDateTime settledAt;

    public WeeklyReward() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
    public LocalDate getWeekStart() { return weekStart; }
    public void setWeekStart(LocalDate weekStart) { this.weekStart = weekStart; }
    public TreeWeekStatus getStatus() { return status; }
    public void setStatus(TreeWeekStatus status) { this.status = status; }
    public String getWinnerUserId() { return winnerUserId; }
    public void setWinnerUserId(String winnerUserId) { this.winnerUserId = winnerUserId; }
    public int getTopTrees() { return topTrees; }
    public void setTopTrees(int topTrees) { this.topTrees = topTrees; }
    public int getTrustPoints() { return trustPoints; }
    public void setTrustPoints(int trustPoints) { this.trustPoints = trustPoints; }
    public LocalDateTime getSettledAt() { return settledAt; }
    public void setSettledAt(LocalDateTime settledAt) { this.settledAt = settledAt; }
}