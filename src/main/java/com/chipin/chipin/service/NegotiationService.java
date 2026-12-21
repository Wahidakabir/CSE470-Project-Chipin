package com.chipin.chipin.service;

import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.NegotiationMessage;
import com.chipin.chipin.model.NegotiationThread;
import com.chipin.chipin.repository.ExpenseRepository;
import com.chipin.chipin.repository.NegotiationThreadRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class NegotiationService {

    /** An expense the signed-in member owes part of. */
    public record Negotiable(Long id, String title, String payer, BigDecimal total,
                             BigDecimal myShare, BigDecimal maxShare) {}

    private final NegotiationThreadRepository threadRepository;
    private final ExpenseRepository expenseRepository;

    public NegotiationService(NegotiationThreadRepository threadRepository,
                              ExpenseRepository expenseRepository) {
        this.threadRepository = threadRepository;
        this.expenseRepository = expenseRepository;
    }

    @Transactional(readOnly = true)
    public List<NegotiationThread> getThreads(String groupId) {
        return threadRepository.findByGroupIdOrderByIdDesc(groupId);
    }

    @Transactional(readOnly = true)
    public List<Negotiable> negotiableExpenses(String groupId, String member) {
        List<Negotiable> result = new ArrayList<>();
        for (Expense e : expenseRepository.findByGroupId(groupId)) {
            String mine = splitKey(e, member);
            if (!isDebt(e) || mine == null || member.equalsIgnoreCase(e.getPaidByUserId())) {
                continue;
            }
            BigDecimal share = money(e.getSplits().get(mine));
            if (share.signum() > 0) {
                result.add(new Negotiable(e.getId(), e.getTitle(), e.getPaidByUserId(),
                        money(e.getTotalAmount()), share, share.add(payerShare(e))));
            }
        }
        return result;
    }

    @Transactional
    public NegotiationThread startThread(String groupId, String debtor, Long expenseId,
                                         BigDecimal proposedShare, String receiptRef, String openingNote) {
        Expense expense = findExpense(groupId, expenseId);
        if (debtor.equalsIgnoreCase(expense.getPaidByUserId())) {
            throw new IllegalStateException("You paid this expense, so you have no share to dispute.");
        }
        BigDecimal offer = checkOffer(expense, debtor, proposedShare);
        boolean alreadyOpen = threadRepository.findByGroupIdOrderByIdDesc(groupId).stream()
                .anyMatch(t -> "OPEN".equals(t.getStatus()) && expenseId.equals(t.getExpenseId())
                        && debtor.equalsIgnoreCase(t.getDebtorName()));
        if (alreadyOpen) {
            throw new IllegalStateException("You already have an open negotiation for this expense.");
        }

        NegotiationThread t = new NegotiationThread();
        t.setGroupId(groupId);
        t.setCreatedBy(debtor);
        t.setExpenseId(expenseId);
        t.setDebtorName(debtor);
        t.setPayerName(expense.getPaidByUserId());
        String title = expense.getTitle() == null ? "Expense #" + expenseId : expense.getTitle();
        t.setExpenseTitle(title.substring(0, Math.min(title.length(), 140)));
        t.setDisputedAmount(money(expense.getTotalAmount()));
        t.setProposedShare(offer);
        t.setLastOfferBy(debtor);
        t.setReceiptRef(receiptRef != null ? receiptRef.trim() : "");
        t.setStatus("OPEN");

        String note = openingNote == null || openingNote.isBlank()
                ? "I propose that my share is ৳" + offer + "." : openingNote.trim();
        addMessage(t, debtor, note, offer);
        return threadRepository.save(t);
    }

    @Transactional
    public void postMessage(Long threadId, String groupId, String sender, String body, BigDecimal counterOffer) {
        NegotiationThread t = openThread(threadId, groupId, sender);
        BigDecimal offer = null;
        if (counterOffer != null) {
            offer = checkOffer(findExpense(groupId, t.getExpenseId()), t.getDebtorName(), counterOffer);
            t.setProposedShare(offer);
            t.setLastOfferBy(sender);
        }
        addMessage(t, sender, body.trim(), offer);
        threadRepository.save(t);
    }

    // Accepting changes what is owed. The difference moves between the debtor's and the payer's shares,
    // so the expense total and everyone else's share stay the same.
    @Transactional
    public void accept(Long threadId, String groupId, String actor, BigDecimal seenShare) {
        NegotiationThread t = openThread(threadId, groupId, actor);
        if (actor.equalsIgnoreCase(t.getLastOfferBy())) {
            throw new IllegalStateException("You made this offer. The other person has to accept it.");
        }
        if (seenShare == null || seenShare.compareTo(t.getProposedShare()) != 0) {
            throw new IllegalStateException("The offer has changed. Check the new amount first.");
        }
        Expense expense = findExpense(groupId, t.getExpenseId());
        BigDecimal agreed = checkOffer(expense, t.getDebtorName(), t.getProposedShare());

        String debtorKey = splitKey(expense, t.getDebtorName());
        String payerKey = splitKey(expense, expense.getPaidByUserId());
        if (payerKey == null) {
            payerKey = expense.getPaidByUserId();
        }
        BigDecimal both = money(expense.getSplits().get(debtorKey)).add(payerShare(expense));
        Map<String, Double> splits = new HashMap<>(expense.getSplits());
        splits.put(debtorKey, agreed.doubleValue());
        splits.put(payerKey, both.subtract(agreed).doubleValue());
        expense.setSplits(splits);
        expenseRepository.save(expense);

        t.setStatus("ACCEPTED");
        threadRepository.save(t);
    }

    @Transactional
    public void reject(Long threadId, String groupId, String actor) {
        NegotiationThread t = threadRepository.findById(threadId)
                .filter(found -> groupId.equals(found.getGroupId()))
                .orElseThrow(() -> new IllegalArgumentException("Negotiation not found."));
        if (!"OPEN".equals(t.getStatus())) {
            throw new IllegalStateException("This negotiation is already closed.");
        }
        // Older chats have no linked expense; whoever started one may close it.
        boolean allowed = t.getExpenseId() == null
                ? actor.equalsIgnoreCase(t.getCreatedBy())
                : involves(t, actor);
        if (!allowed) {
            throw new IllegalStateException("Only the people in this negotiation can close it.");
        }
        t.setStatus("REJECTED");
        threadRepository.save(t);
    }

    // Open, linked to an expense, in this group, and the actor is one of the two people.
    private NegotiationThread openThread(Long threadId, String groupId, String actor) {
        NegotiationThread t = threadRepository.findById(threadId)
                .filter(found -> groupId.equals(found.getGroupId()))
                .orElseThrow(() -> new IllegalArgumentException("Negotiation not found."));
        if (!"OPEN".equals(t.getStatus())) {
            throw new IllegalStateException("This negotiation is already closed.");
        }
        if (t.getExpenseId() == null) {
            throw new IllegalStateException("This is an old chat with no linked expense. Close it and start a new one.");
        }
        if (!involves(t, actor)) {
            throw new IllegalStateException("Only the payer and the person disputing can do that.");
        }
        return t;
    }

    private boolean involves(NegotiationThread t, String actor) {
        return actor.equalsIgnoreCase(t.getDebtorName()) || actor.equalsIgnoreCase(t.getPayerName());
    }

    private Expense findExpense(String groupId, Long expenseId) {
        if (expenseId == null) {
            throw new IllegalArgumentException("Choose an expense.");
        }
        return expenseRepository.findById(expenseId)
                .filter(e -> groupId.equals(e.getGroupId()) && isDebt(e))
                .orElseThrow(() -> new IllegalArgumentException("Expense not found in this group."));
    }

    private BigDecimal checkOffer(Expense expense, String debtor, BigDecimal offer) {
        String key = splitKey(expense, debtor);
        if (key == null) {
            throw new IllegalStateException("That person has no share in this expense.");
        }
        BigDecimal max = money(expense.getSplits().get(key)).add(payerShare(expense));
        if (offer == null || offer.signum() < 0 || offer.compareTo(max) > 0) {
            throw new IllegalArgumentException("The share must be between ৳0 and ৳" + max + ".");
        }
        return offer.setScale(2, RoundingMode.HALF_UP);
    }

    // The same expenses the debts page counts.
    private static boolean isDebt(Expense e) {
        return "APPROVED".equals(e.getStatus()) && !"Emergency Expense".equals(e.getCategory())
                && e.getPaidByUserId() != null && e.getSplits() != null;
    }

    private static String splitKey(Expense e, String name) {
        if (e.getSplits() == null) {
            return null;
        }
        return e.getSplits().keySet().stream().filter(k -> k.equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    private static BigDecimal payerShare(Expense e) {
        String key = splitKey(e, e.getPaidByUserId());
        return money(key == null ? null : e.getSplits().get(key));
    }

    private static BigDecimal money(Double value) {
        return BigDecimal.valueOf(value == null ? 0 : value).setScale(2, RoundingMode.HALF_UP);
    }

    private void addMessage(NegotiationThread t, String sender, String body, BigDecimal offer) {
        NegotiationMessage msg = new NegotiationMessage();
        msg.setThread(t);
        msg.setSender(sender);
        msg.setBody(body.substring(0, Math.min(body.length(), 600)));
        msg.setCounterOffer(offer);
        t.getMessages().add(msg);
    }
}
