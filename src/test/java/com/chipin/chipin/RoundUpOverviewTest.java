package com.chipin.chipin;

import com.chipin.chipin.dto.RoundUpOverview;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Feature 3: progress toward the next saving target on the round-up page.
class RoundUpOverviewTest {

    private RoundUpOverview savedSoFar(String amount) {
        return new RoundUpOverview(null, new BigDecimal(amount), BigDecimal.ZERO, BigDecimal.ZERO,
                List.of(), List.of(), false, List.of());
    }

    @Test
    void startsAtTheFirstTarget() {
        RoundUpOverview o = savedSoFar("0");
        assertEquals(new BigDecimal("50"), o.getNextMilestone());
        assertEquals(BigDecimal.ZERO, o.getPreviousMilestone());
        assertEquals(0, o.getMilestonePercent());
    }

    @Test
    void measuresProgressWithinTheCurrentStretch() {
        RoundUpOverview o = savedSoFar("75");
        assertEquals(new BigDecimal("100"), o.getNextMilestone());
        assertEquals(new BigDecimal("50"), o.getPreviousMilestone());
        assertEquals(50, o.getMilestonePercent());
        assertEquals(new BigDecimal("25"), o.getToNextMilestone());
    }

    @Test
    void movesToTheNextTargetOnceOneIsReached() {
        RoundUpOverview o = savedSoFar("100");
        assertEquals(new BigDecimal("250"), o.getNextMilestone());
        assertEquals(0, o.getMilestonePercent());
    }

    @Test
    void keepsGoingInStepsOf5000AfterTheFixedTargets() {
        RoundUpOverview o = savedSoFar("12000");
        assertEquals(new BigDecimal("15000"), o.getNextMilestone());
        assertEquals(new BigDecimal("10000"), o.getPreviousMilestone());
        assertEquals(40, o.getMilestonePercent());
    }
}
