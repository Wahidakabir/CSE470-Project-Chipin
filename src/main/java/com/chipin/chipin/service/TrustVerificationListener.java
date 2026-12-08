package com.chipin.chipin.service;

import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.model.VerificationStatus;
import org.springframework.stereotype.Component;

// Feature 17: reports a lost dispute. The payment verification service calls this listener
// inside its own transaction, so the trust event is saved together with the admin's decision.
@Component
public class TrustVerificationListener implements PaymentVerificationLifecycleListener {

    private final TrustService trustService;

    public TrustVerificationListener(TrustService trustService) {
        this.trustService = trustService;
    }

    @Override
    public void onVerificationRejected(PaymentVerification verification) {
        // A first rejection by the receiver is not penalised. Only an administrator
        // upholding a dispute counts as a lost dispute.
        if (verification == null || verification.getStatus() != VerificationStatus.RESOLVED_REJECTED) {
            return;
        }
        trustService.recordEvent(
                verification.getGroupId(),
                verification.getFromUserId(),
                TrustEventType.DISPUTE_LOST,
                "Payment claim #" + verification.getId() + " of ৳" + verification.getAmount()
                        + " to " + verification.getToUserId()
                        + " was disputed, and the administrator upheld the rejection.",
                "PAYMENT_VERIFICATION",
                verification.getId());
    }
}