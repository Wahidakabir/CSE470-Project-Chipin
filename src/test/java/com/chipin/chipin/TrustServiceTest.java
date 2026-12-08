package com.chipin.chipin;

import com.chipin.chipin.dto.TrustView;
import com.chipin.chipin.model.TrustEvent;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.model.TrustLevel;
import com.chipin.chipin.model.TrustScore;
import com.chipin.chipin.repository.TrustEventRepository;
import com.chipin.chipin.repository.TrustScoreRepository;
import com.chipin.chipin.service.TrustPolicy;
import com.chipin.chipin.service.TrustService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TrustServiceTest {

    private static final String GROUP = "group_01";
    private static final List<String> MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final Map<String, TrustScore> scores = new HashMap<>();
    private final List<TrustEvent> events = new ArrayList<>();
    private final TrustScoreRepository scoreRepo = mock(TrustScoreRepository.class);
    private final TrustEventRepository eventRepo = mock(TrustEventRepository.class);
    private final TrustService service;

    TrustServiceTest() {
        when(scoreRepo.findByUserIdForUpdate(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(scores.get(inv.getArgument(0))));
        when(scoreRepo.findByUserId(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(scores.get(inv.getArgument(0))));
        when(scoreRepo.save(any(TrustScore.class))).thenAnswer(inv -> {
            TrustScore s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId((long) scores.size() + 1);
            }
            scores.put(s.getUserId(), s);
            return s;
        });
        when(eventRepo.findByIdempotencyKey(anyString())).thenAnswer(inv ->
                events.stream().filter(e -> e.getIdempotencyKey().equals(inv.getArgument(0))).findFirst());
        when(eventRepo.findById(any())).thenAnswer(inv ->
                events.stream().filter(e -> e.getId().equals(inv.getArgument(0))).findFirst());
        when(eventRepo.findByUserIdOrderByIdDesc(anyString())).thenAnswer(inv ->
                events.stream().filter(e -> e.getUserId().equals(inv.getArgument(0)))
                        .sorted(Comparator.comparing(TrustEvent::getId).reversed()).toList());
        when(eventRepo.save(any(TrustEvent.class))).thenAnswer(inv -> {
            TrustEvent e = inv.getArgument(0);
            e.setId((long) events.size() + 1);
            events.add(e);
            return e;
        });
        service = new TrustService(scoreRepo, eventRepo, new TrustPolicy(40, 75), MEMBERS);
    }

    private TrustEvent ev(String user, TrustEventType type, long sourceId) {
        return service.recordEvent(GROUP, user, type, "Test detail", "INSTALLMENT_ITEM", sourceId);
    }

    private int score(String user) {
        return service.scoreOf(user);
    }

    @Test
    void aNewMemberStartsAtFiftyAndIsTrusted() {
        assertEquals(50, score("Afifa"));
        assertEquals(TrustLevel.TRUSTED, service.tierOf("Afifa"));
    }

    @Test
    void aDuplicateEventIsIgnoredAndCountsOnce() {
        ev("Afifa", TrustEventType.INSTALLMENT_COMPLETED, 42);
        ev("Afifa", TrustEventType.INSTALLMENT_COMPLETED, 42);

        assertEquals(1, events.size());
        assertEquals(55, score("Afifa"));
    }

    @Test
    void differentSourcesCountSeparately() {
        ev("Afifa", TrustEventType.INSTALLMENT_COMPLETED, 42);
        ev("Afifa", TrustEventType.INSTALLMENT_COMPLETED, 43);

        assertEquals(60, score("Afifa"));
    }

    @Test
    void theScoreClampsAtZeroButTheLedgerKeepsTheRealTotal() {
        for (long i = 1; i <= 10; i++) {
            ev("Afifa", TrustEventType.INSTALLMENT_DEFAULTED, i);
        }

        assertEquals(0, score("Afifa"));
        assertEquals(-100, scores.get("Afifa").getRawTotal());
        assertTrue(service.isLedgerIntact("Afifa"));
    }

    @Test
    void aGoodEventAtOneHundredIsRecordedButTheScoreStaysAtOneHundred() {
        for (long i = 1; i <= 10; i++) {
            ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, i);
        }
        assertEquals(100, score("Afifa"));

        ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, 11);

        TrustEvent last = events.get(events.size() - 1);
        assertEquals(11, events.size());
        assertEquals(100, last.getScoreAfter());
        assertEquals(105, last.getRawTotalAfter());
        assertTrue(last.getReason().contains("limit reached"));
    }

    @Test
    void theSameEventsInADifferentOrderGiveTheSameScore() {
        // Nine on-time repayments, then +5, -15 and +5 in two different orders.
        for (long i = 1; i <= 9; i++) ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, i);
        ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, 101);
        ev("Afifa", TrustEventType.DISPUTE_LOST, 102);
        ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, 103);
        int first = score("Afifa");

        scores.clear();
        events.clear();
        for (long i = 1; i <= 9; i++) ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, i);
        ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, 103);
        ev("Afifa", TrustEventType.DISPUTE_LOST, 102);
        ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, 101);
        int second = score("Afifa");

        assertEquals(first, second);
    }

    @Test
    void everyEventHasAStatedReason() {
        ev("Afifa", TrustEventType.ANOMALY_CONFIRMED, 1);
        ev("Afifa", TrustEventType.LATE_REPAYMENT, 2);

        for (TrustEvent e : events) {
            assertNotNull(e.getReason());
            assertFalse(e.getReason().isBlank());
        }
    }

    @Test
    void aBlankReasonIsRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                service.recordEvent(GROUP, "Afifa", TrustEventType.ON_TIME_REPAYMENT, " ", "INSTALLMENT_ITEM", 1L));
    }

    @Test
    void anUnknownMemberIsRejected() {
        assertThrows(IllegalArgumentException.class, () ->
                service.recordEvent(GROUP, "Stranger", TrustEventType.ON_TIME_REPAYMENT, "Paid", "INSTALLMENT_ITEM", 1L));
        assertThrows(IllegalArgumentException.class, () -> service.scoreOf("Stranger"));
    }

    @Test
    void aReversalAddsACompensatingEventAndKeepsTheOriginal() {
        ev("Afifa", TrustEventType.DISPUTE_LOST, 7);
        assertEquals(35, score("Afifa"));
        Long originalId = events.get(0).getId();

        TrustEvent reversal = service.reverseEvent(originalId, "Dispute decided in the member's favour");

        assertEquals(50, score("Afifa"));
        assertEquals(2, events.size());
        assertEquals(-15, events.get(0).getPoints());
        assertEquals(originalId, reversal.getReversesEventId());
        assertTrue(service.isLedgerIntact("Afifa"));
    }

    @Test
    void reversingTwiceCountsOnceAndReversingAReversalIsRefused() {
        ev("Afifa", TrustEventType.DISPUTE_LOST, 7);
        Long originalId = events.get(0).getId();

        service.reverseEvent(originalId, "First time");
        service.reverseEvent(originalId, "Second time");
        assertEquals(2, events.size());

        Long reversalId = events.get(1).getId();
        assertThrows(IllegalArgumentException.class, () -> service.reverseEvent(reversalId, "Undo the undo"));
    }

    @Test
    void tierOfReadsTheSameRulesAsTheScore() {
        for (long i = 1; i <= 10; i++) {
            ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, i);
        }
        assertEquals(TrustLevel.HIGH_TRUST, service.tierOf("Afifa"));

        for (long i = 1; i <= 5; i++) {
            ev("Sayma", TrustEventType.ANOMALY_CONFIRMED, i);
        }
        assertEquals(TrustLevel.NEW, service.tierOf("Sayma"));
    }
    
    @Test
    void everyMemberSeesTheSameGroupScores() {
        ev("Afifa", TrustEventType.ON_TIME_REPAYMENT, 1);
        ev("Sayma", TrustEventType.ANOMALY_CONFIRMED, 2);

        List<TrustView.MemberRow> fromAfifa = service.groupOverview("Afifa", MEMBERS);
        List<TrustView.MemberRow> fromSayma = service.groupOverview("Sayma", MEMBERS);

        assertEquals(4, fromAfifa.size());
        assertEquals(55, fromAfifa.get(0).getScore());
        assertEquals(40, fromAfifa.get(3).getScore());
        for (int i = 0; i < fromAfifa.size(); i++) {
            assertEquals(fromAfifa.get(i).getScore(), fromSayma.get(i).getScore());
        }
        assertEquals(1, fromSayma.stream().filter(TrustView.MemberRow::isYou).count());
    }
}