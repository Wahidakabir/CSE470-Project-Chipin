package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "negotiation_messages")
public class NegotiationMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "thread_id", nullable = false)
    private NegotiationThread thread;

    @Column(name = "sender", nullable = false, length = 80)
    private String sender;

    @Column(name = "body", nullable = false, length = 600)
    private String body;

    @Column(name = "counter_offer", precision = 15, scale = 2)
    private BigDecimal counterOffer;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public NegotiationThread getThread() { return thread; }
    public void setThread(NegotiationThread thread) { this.thread = thread; }
    public String getSender() { return sender; }
    public void setSender(String sender) { this.sender = sender; }
    public String getBody() { return body; }
    public void setBody(String body) { this.body = body; }
    public BigDecimal getCounterOffer() { return counterOffer; }
    public void setCounterOffer(BigDecimal counterOffer) { this.counterOffer = counterOffer; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}