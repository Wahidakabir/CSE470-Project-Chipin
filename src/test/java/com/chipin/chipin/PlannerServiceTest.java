package com.chipin.chipin;

import com.chipin.chipin.dto.PlannerComparison;
import com.chipin.chipin.model.PlannerScenario;
import com.chipin.chipin.model.PlannerScenario.Type;
import com.chipin.chipin.repository.PlannerScenarioRepository;
import com.chipin.chipin.service.PlannerService;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class PlannerServiceTest {

    private final PlannerService service =
            new PlannerService(InMemoryRepository.create(PlannerScenarioRepository.class));

    private static BigDecimal bd(String v) { return new BigDecimal(v); }

    private PlannerScenario loan(String owner, String name, String rate) {
        return service.create(owner, name, Type.LOAN, bd("100000"), bd(rate), 24);
    }

    @Test
    void aValidScenarioIsSavedAndListed() {
        loan("Afifa", "Laptop", "12");
        assertEquals(1, service.listFor("Afifa").size());
        assertEquals(0, service.listFor("Sayma").size());
    }

    @Test
    void badInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", " ", Type.LOAN, bd("100"), bd("5"), 12));
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "x".repeat(81), Type.LOAN, bd("100"), bd("5"), 12));
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "A", Type.LOAN, bd("0"), bd("5"), 12));
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "A", Type.LOAN, bd("100"), bd("101"), 12));
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "A", Type.LOAN, bd("100"), bd("-1"), 12));
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "A", Type.LOAN, bd("100"), bd("5"), 0));
        assertThrows(IllegalArgumentException.class, () -> service.create("Afifa", "A", Type.LOAN, bd("100"), bd("5"), 361));
    }

    @Test
    void anotherMemberCannotViewEditOrDelete() {
        PlannerScenario s = loan("Afifa", "Laptop", "12");
        assertThrows(SecurityException.class, () -> service.resultFor(s.getId(), "Sayma"));
        assertThrows(SecurityException.class,
                () -> service.update(s.getId(), "Sayma", "Hack", bd("1"), bd("1"), 1));
        assertThrows(SecurityException.class, () -> service.delete(s.getId(), "Sayma"));
    }

    @Test
    void anArchivedScenarioCannotBeEditedUntilRestored() {
        PlannerScenario s = loan("Afifa", "Laptop", "12");
        service.archive(s.getId(), "Afifa");
        assertThrows(IllegalStateException.class,
                () -> service.update(s.getId(), "Afifa", "New", bd("500"), bd("5"), 12));

        service.restore(s.getId(), "Afifa");
        service.update(s.getId(), "Afifa", "New", bd("500"), bd("5"), 12);
        assertEquals("New", service.resultFor(s.getId(), "Afifa").getScenario().getName());
    }

    @Test
    void updateChangesTheCalculatedResult() {
        PlannerScenario s = loan("Afifa", "Laptop", "12");
        BigDecimal before = service.resultFor(s.getId(), "Afifa").getPeriodicAmount();
        service.update(s.getId(), "Afifa", "Laptop", bd("100000"), bd("0"), 24);
        assertNotEquals(before, service.resultFor(s.getId(), "Afifa").getPeriodicAmount());
    }

    @Test
    void deleteRemovesTheScenario() {
        PlannerScenario s = loan("Afifa", "Laptop", "12");
        service.delete(s.getId(), "Afifa");
        assertEquals(0, service.listFor("Afifa").size());
    }

    @Test
    void twoLoansCanBeComparedAndTheCheaperOneIsNamed() {
        PlannerScenario low = loan("Afifa", "Low rate", "8");
        PlannerScenario high = loan("Afifa", "High rate", "14");
        PlannerComparison c = service.compare(low.getId(), high.getId(), "Afifa");
        assertTrue(c.getVerdict().startsWith("Low rate"));
    }

    @Test
    void aLoanAndASavingsPlanCannotBeCompared() {
        PlannerScenario l = loan("Afifa", "Loan", "12");
        PlannerScenario sv = service.create("Afifa", "Save", Type.SAVINGS, bd("500"), bd("6"), 12);
        assertThrows(IllegalArgumentException.class, () -> service.compare(l.getId(), sv.getId(), "Afifa"));
        assertThrows(IllegalArgumentException.class, () -> service.compare(l.getId(), l.getId(), "Afifa"));
    }
}