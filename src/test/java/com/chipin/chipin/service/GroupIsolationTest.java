package com.chipin.chipin.service;

import com.chipin.chipin.model.NegotiationThread;
import com.chipin.chipin.model.TemporaryMembership;
import com.chipin.chipin.repository.NegotiationThreadRepository;
import com.chipin.chipin.repository.TemporaryMembershipRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class GroupIsolationTest {

    @Test
    void outsidersAreNotMembers() {
        BillWorkspace ws = new BillWorkspace("grp_a", List.of("Sam", "Rumi"));
        assertEquals("Sam", ws.requireMember("sam"));
        assertThrows(IllegalStateException.class, () -> ws.requireMember("Eve"));
    }

    @Test
    void anotherGroupCannotResolveANegotiation() {
        NegotiationThreadRepository repository = mock(NegotiationThreadRepository.class);
        NegotiationThread thread = new NegotiationThread();
        thread.setGroupId("grp_a");
        when(repository.findById(1L)).thenReturn(Optional.of(thread));

        NegotiationService service = new NegotiationService(repository, mock(com.chipin.chipin.repository.ExpenseRepository.class));
        assertThrows(IllegalArgumentException.class, () -> service.reject(1L, "grp_b", "Sam"));
        verify(repository, never()).save(any());
    }

    @Test
    void membershipStaysActiveOnItsEndDate() {
        TemporaryMembershipRepository repository = mock(TemporaryMembershipRepository.class);
        TemporaryMembership membership = new TemporaryMembership();
        membership.setEndDate(LocalDate.now());
        when(repository.findByGroupIdOrderByIdDesc("grp_a")).thenReturn(List.of(membership));

        new TemporaryMembershipService(repository).getMemberships("grp_a");
        assertEquals("ACTIVE", membership.getStatus());
    }
}
