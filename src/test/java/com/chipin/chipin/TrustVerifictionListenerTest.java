package com.chipin.chipin;

import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.model.VerificationStatus;
import com.chipin.chipin.service.TrustService;
import com.chipin.chipin.service.TrustVerificationListener;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class TrustVerificationListenerTest {

    private PaymentVerification claim(VerificationStatus status) {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(12L);
        pv.setGroupId("group_01");
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setAmount(new BigDecimal("200.00"));
        pv.setStatus(status);
        return pv;
    }

    @Test
    void anUpheldDisputeRecordsDisputeLostForTheDebtor() {
        TrustService trust = mock(TrustService.class);

        new TrustVerificationListener(trust).onVerificationRejected(claim(VerificationStatus.RESOLVED_REJECTED));

        verify(trust).recordEvent(eq("group_01"), eq("Afifa"), eq(TrustEventType.DISPUTE_LOST),
                anyString(), eq("PAYMENT_VERIFICATION"), eq(12L));
    }

    @Test
    void aFirstRejectionIsNotPenalised() {
        TrustService trust = mock(TrustService.class);

        new TrustVerificationListener(trust).onVerificationRejected(claim(VerificationStatus.REJECTED));

        verify(trust, never()).recordEvent(any(), any(), any(), any(), any(), any());
    }
}