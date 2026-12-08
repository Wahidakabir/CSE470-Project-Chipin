package com.chipin.chipin;

import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.model.TrustLevel;
import com.chipin.chipin.service.TrustPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrustPolicyTest {

    private final TrustPolicy policy = new TrustPolicy(40, 75);

    @Test
    void levelBoundariesAreExact() {
        assertEquals(TrustLevel.NEW, policy.levelFor(39));
        assertEquals(TrustLevel.TRUSTED, policy.levelFor(40));
        assertEquals(TrustLevel.TRUSTED, policy.levelFor(74));
        assertEquals(TrustLevel.HIGH_TRUST, policy.levelFor(75));
    }

    @Test
    void clampKeepsTheScoreBetweenZeroAndOneHundred() {
        assertEquals(0, policy.clamp(-100));
        assertEquals(0, policy.clamp(-1));
        assertEquals(50, policy.clamp(50));
        assertEquals(100, policy.clamp(101));
        assertEquals(100, policy.clamp(500));
    }

    @Test
    void invalidThresholdsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TrustPolicy(0, 75));
        assertThrows(IllegalArgumentException.class, () -> new TrustPolicy(75, 40));
        assertThrows(IllegalArgumentException.class, () -> new TrustPolicy(40, 101));
    }

    @Test
    void pointValuesMatchTheSpec() {
        assertEquals(5, TrustEventType.ON_TIME_REPAYMENT.getDefaultPoints());
        assertEquals(-5, TrustEventType.LATE_REPAYMENT.getDefaultPoints());
        assertEquals(5, TrustEventType.INSTALLMENT_COMPLETED.getDefaultPoints());
        assertEquals(-15, TrustEventType.INSTALLMENT_DEFAULTED.getDefaultPoints());
        assertEquals(-15, TrustEventType.DISPUTE_LOST.getDefaultPoints());
        assertEquals(-10, TrustEventType.ANOMALY_CONFIRMED.getDefaultPoints());
    }
}