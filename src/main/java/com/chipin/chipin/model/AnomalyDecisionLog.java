package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

// Every decision about a flag (raised, confirmed, dismissed). Rows are never deleted.
@Entity
@Table(name = "anomaly_decision_log")
public class AnomalyDecisionLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "flag_id")
    private Long flagId;

    @Column(name = "action", nullable = false, length = 40)
    private String action;

    @Column(name = "actor_id", nullable = false, length = 60)
    private String actorId;

    @Column(name = "note", length = 255)
    private String note;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public AnomalyDecisionLog() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getFlagId() { return flagId; }
    public void setFlagId(Long flagId) { this.flagId = flagId; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getActorId() { return actorId; }
    public void setActorId(String actorId) { this.actorId = actorId; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}