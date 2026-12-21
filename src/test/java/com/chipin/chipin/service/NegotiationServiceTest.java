package com.chipin.chipin.service;

import com.chipin.chipin.model.Expense;
import com.chipin.chipin.model.NegotiationThread;
import com.chipin.chipin.repository.ExpenseRepository;
import com.chipin.chipin.repository.NegotiationThreadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class NegotiationServiceTest {

    private final NegotiationThreadRepository threads = mock(NegotiationThreadRepository.class);
    private final ExpenseRepository expenses = mock(ExpenseRepository.class);
    private final NegotiationService service = new NegotiationService(threads, expenses);
    private final Expense expense = new Expense();
    private final NegotiationThread thread = new NegotiationThread();

    @BeforeEach
    void setUp() {
        expense.setGroupId("grp_a");
        expense.setStatus("APPROVED");
        expense.setPaidByUserId("Sam");
        expense.setTotalAmount(900);
        expense.setSplits(new HashMap<>(Map.of("Sam", 300.0, "Rumi", 300.0, "Eve", 300.0)));
        thread.setGroupId("grp_a");
        thread.setStatus("OPEN");
        thread.setExpenseId(5L);
        thread.setDebtorName("Rumi");
        thread.setPayerName("Sam");
        thread.setLastOfferBy("Rumi");
        thread.setProposedShare(new BigDecimal("200.00"));
        when(expenses.findById(5L)).thenReturn(Optional.of(expense));
        when(threads.findById(1L)).thenReturn(Optional.of(thread));
    }

    @Test
    void acceptingMovesTheDifferenceToThePayer() {
        service.accept(1L, "grp_a", "Sam", new BigDecimal("200"));
        assertEquals(200.0, expense.getSplits().get("Rumi"));
        assertEquals(400.0, expense.getSplits().get("Sam"));
        assertEquals(300.0, expense.getSplits().get("Eve"));
        assertEquals("ACCEPTED", thread.getStatus());
    }

    @Test
    void youCannotAcceptYourOwnOffer() {
        assertThrows(IllegalStateException.class,
                () -> service.accept(1L, "grp_a", "Rumi", new BigDecimal("200")));
    }

    @Test
    void otherMembersCannotAccept() {
        assertThrows(IllegalStateException.class,
                () -> service.accept(1L, "grp_a", "Eve", new BigDecimal("200")));
    }

    @Test
    void offerCannotShiftCostOntoOthers() {
        assertThrows(IllegalArgumentException.class,
                () -> service.postMessage(1L, "grp_a", "Sam", "no", new BigDecimal("601")));
    }
}
