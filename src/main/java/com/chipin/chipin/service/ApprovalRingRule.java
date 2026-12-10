package com.chipin.chipin.service;

import com.chipin.chipin.model.ExpenseProposal;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.ExpenseProposalRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

// Two members repeatedly vote YES on each other's proposals within 30 days.
@Component
public class ApprovalRingRule implements AnomalyRule {

    public static final String NAME = "APPROVAL_RING";
    private static final int WINDOW_DAYS = 30;

    private final ExpenseProposalRepository proposals;

    public ApprovalRingRule(ExpenseProposalRepository proposals) {
        this.proposals = proposals;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.PROPOSAL; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<ExpenseProposal> found = proposals.findById(context.recordId());
        if (found.isEmpty() || found.get().getVotes() == null || found.get().getProposedByUserId() == null) {
            return Optional.empty();
        }
        ExpenseProposal p = found.get();
        String proposer = p.getProposedByUserId();
        LocalDateTime since = context.now().minusDays(WINDOW_DAYS);
        List<ExpenseProposal> all = proposals.findAll();

        for (Map.Entry<String, String> vote : p.getVotes().entrySet()) {
            String voter = vote.getKey();
            if (!"YES".equals(vote.getValue()) || voter.equals(proposer)) {
                continue;
            }
            long mutual = all.stream()
                    .filter(q -> q.getCreatedAt() != null && !q.getCreatedAt().isBefore(since))
                    .filter(q -> q.getVotes() != null)
                    .filter(q -> (proposer.equals(q.getProposedByUserId()) && "YES".equals(q.getVotes().get(voter)))
                            || (voter.equals(q.getProposedByUserId()) && "YES".equals(q.getVotes().get(proposer))))
                    .count();
            if (mutual >= threshold.longValue()) {
                String reason = String.format(Locale.ROOT,
                        "%s and %s approved each other's proposals %d times in the last %d days (the limit is %s times).",
                        proposer, voter, mutual, WINDOW_DAYS, AnomalyRule.number(threshold));
                return Optional.of(new AnomalyFinding(proposer, List.of(proposer, voter), reason));
            }
        }
        return Optional.empty();
    }
}