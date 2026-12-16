package com.chipin.chipin.service;

import com.chipin.chipin.model.NegotiationMessage;
import com.chipin.chipin.model.NegotiationThread;
import com.chipin.chipin.repository.NegotiationThreadRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Service
public class NegotiationService {

    private final NegotiationThreadRepository threadRepository;

    public NegotiationService(NegotiationThreadRepository threadRepository) {
        this.threadRepository = threadRepository;
    }

    @Transactional(readOnly = true)
    public List<NegotiationThread> getThreads(String groupId) {
        return threadRepository.findByGroupIdOrderByIdDesc(groupId);
    }

    @Transactional
    public NegotiationThread startThread(String groupId, String createdBy, String expenseTitle,
                                         BigDecimal disputedAmount, BigDecimal proposedShare,
                                         String receiptRef, String openingNote) {
        NegotiationThread t = new NegotiationThread();
        t.setGroupId(groupId);
        t.setCreatedBy(createdBy);
        t.setExpenseTitle(expenseTitle.trim());
        t.setDisputedAmount(disputedAmount);
        t.setProposedShare(proposedShare);
        t.setReceiptRef(receiptRef != null ? receiptRef.trim() : "");
        t.setStatus("OPEN");

        if (openingNote != null && !openingNote.isBlank()) {
            NegotiationMessage msg = new NegotiationMessage();
            msg.setThread(t);
            msg.setSender(createdBy);
            msg.setBody(openingNote.trim());
            msg.setCounterOffer(proposedShare.setScale(2, RoundingMode.HALF_UP));
            t.getMessages().add(msg);
        }
        return threadRepository.save(t);
    }

    @Transactional
    public void postMessage(Long threadId, String sender, String body, BigDecimal counterOffer) {
        NegotiationThread t = threadRepository.findById(threadId)
                .orElseThrow(() -> new IllegalArgumentException("Negotiation thread not found: " + threadId));
        NegotiationMessage msg = new NegotiationMessage();
        msg.setThread(t);
        msg.setSender(sender);
        msg.setBody(body.trim());
        if (counterOffer != null) {
            BigDecimal scaled = counterOffer.setScale(2, RoundingMode.HALF_UP);
            msg.setCounterOffer(scaled);
            t.setProposedShare(scaled);
        }
        t.getMessages().add(msg);
        threadRepository.save(t);
    }

    @Transactional
    public void resolveThread(Long threadId, String decision) {
        NegotiationThread t = threadRepository.findById(threadId)
                .orElseThrow(() -> new IllegalArgumentException("Negotiation thread not found: " + threadId));
        t.setStatus("ACCEPTED".equalsIgnoreCase(decision) ? "ACCEPTED" : "REJECTED");
        threadRepository.save(t);
    }
}