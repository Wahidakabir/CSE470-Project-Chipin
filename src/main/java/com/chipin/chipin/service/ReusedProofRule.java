package com.chipin.chipin.service;

import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// The same proof file was already used in another claim. The first upload is never flagged.
@Component
public class ReusedProofRule implements AnomalyRule {

    public static final String NAME = "REUSED_PROOF";

    private final PaymentVerificationRepository verifications;

    public ReusedProofRule(PaymentVerificationRepository verifications) {
        this.verifications = verifications;
    }

    @Override public String ruleName() { return NAME; }
    @Override public RecordType recordType() { return RecordType.PAYMENT_VERIFICATION; }

    @Override
    public Optional<AnomalyFinding> evaluate(RuleContext context, BigDecimal threshold) {
        Optional<PaymentVerification> found = verifications.findById(context.recordId());
        if (found.isEmpty() || found.get().getFileSha256() == null) {
            return Optional.empty();
        }
        PaymentVerification pv = found.get();
        long earlier = verifications.findByFileSha256(pv.getFileSha256()).stream()
                .filter(o -> !o.getId().equals(pv.getId()))
                .count();
        if (earlier <= threshold.longValue()) {
            return Optional.empty();
        }
        String reason = String.format(Locale.ROOT,
                "This payment proof file was already used in %d other claim(s) (the limit is %s earlier uses).",
                earlier, AnomalyRule.number(threshold));
        return Optional.of(new AnomalyFinding(pv.getFromUserId(),
                List.of(pv.getFromUserId(), pv.getToUserId()), reason));
    }
}