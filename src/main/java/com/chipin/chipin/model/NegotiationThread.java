package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "negotiation_threads")
public class NegotiationThread {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "group_id", nullable = false)
    private String groupId = "group_01";

    @Column(name = "expense_title", nullable = false, length = 140)
    private String expenseTitle;

    @Column(name = "disputed_amount", precision = 15, scale = 2, nullable = false)
    private BigDecimal disputedAmount;

    @Column(name = "proposed_share", precision = 15, scale = 2, nullable = false)
    private BigDecimal proposedShare;

    @Column(name = "created_by", nullable = false, length = 80)
    private String createdBy;

    @Column(name = "receipt_ref", length = 160)
    private String receiptRef;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "OPEN";

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @OneToMany(mappedBy = "thread", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("id ASC")
    private List<NegotiationMessage> messages = new ArrayList<>();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) { this.groupId = groupId; }
    public String getExpenseTitle() { return expenseTitle; }
    public void setExpenseTitle(String expenseTitle) { this.expenseTitle = expenseTitle; }
    public BigDecimal getDisputedAmount() { return disputedAmount; }
    public void setDisputedAmount(BigDecimal disputedAmount) { this.disputedAmount = disputedAmount.setScale(2, RoundingMode.HALF_UP); }
    public BigDecimal getProposedShare() { return proposedShare; }
    public void setProposedShare(BigDecimal proposedShare) { this.proposedShare = proposedShare.setScale(2, RoundingMode.HALF_UP); }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public String getReceiptRef() { return receiptRef; }
    public void setReceiptRef(String receiptRef) { this.receiptRef = receiptRef; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public List<NegotiationMessage> getMessages() { return messages; }
    public void setMessages(List<NegotiationMessage> messages) { this.messages = messages; }

    // The expense being negotiated, and the two people involved. Empty on chats made before this was added.
    @Column(name = "expense_id")
    private Long expenseId;

    @Column(name = "debtor_name", length = 80)
    private String debtorName;

    @Column(name = "payer_name", length = 80)
    private String payerName;

    // Who made the current offer. Only the other person can accept it.
    @Column(name = "last_offer_by", length = 80)
    private String lastOfferBy;

    public Long getExpenseId() { return expenseId; }
    public void setExpenseId(Long expenseId) { this.expenseId = expenseId; }
    public String getDebtorName() { return debtorName; }
    public void setDebtorName(String debtorName) { this.debtorName = debtorName; }
    public String getPayerName() { return payerName; }
    public void setPayerName(String payerName) { this.payerName = payerName; }
    public String getLastOfferBy() { return lastOfferBy; }
    public void setLastOfferBy(String lastOfferBy) { this.lastOfferBy = lastOfferBy; }
}
