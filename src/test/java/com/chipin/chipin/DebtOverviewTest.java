package com.chipin.chipin;

import com.chipin.chipin.dto.DebtEdge;
import com.chipin.chipin.dto.DebtOverview;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Feature 1: the "You owe / You are owed" totals for the signed-in member.
class DebtOverviewTest {

    private DebtOverview overviewOf(DebtEdge... payments) {
        return new DebtOverview(List.of(), List.of(), List.of(payments), List.of(), 0, 0);
    }

    @Test
    void addsUpWhatAMemberMustPayAndIsOwed() {
        DebtOverview o = overviewOf(
                new DebtEdge("Sayma", "Mufliha", new BigDecimal("300.00")),
                new DebtEdge("Afifa", "Mufliha", new BigDecimal("150.50")),
                new DebtEdge("Mufliha", "Musarrat", new BigDecimal("40.00")));
        assertEquals(new BigDecimal("40.00"), o.youOwe("Mufliha"));
        assertEquals(new BigDecimal("450.50"), o.owedToYou("Mufliha"));
    }

    @Test
    void matchesNamesIgnoringCaseAndSpaces() {
        DebtOverview o = overviewOf(new DebtEdge("Sayma", "Mufliha", new BigDecimal("10")));
        assertEquals(new BigDecimal("10"), o.owedToYou("  mufliha "));
    }

    @Test
    void isZeroForAMemberWithNoDebtsOrNoName() {
        DebtOverview o = overviewOf(new DebtEdge("Sayma", "Mufliha", new BigDecimal("10")));
        assertEquals(BigDecimal.ZERO, o.youOwe("Afifa"));
        assertEquals(BigDecimal.ZERO, o.owedToYou(null));
    }
}
