package com.chipin.chipin;

import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.model.PlantedTree;
import com.chipin.chipin.model.PlantingBatch;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.model.TreeWeekStatus;
import com.chipin.chipin.model.TrustEvent;
import com.chipin.chipin.model.TrustScore;
import com.chipin.chipin.model.WeeklyReward;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.repository.PlantedTreeRepository;
import com.chipin.chipin.repository.PlantingBatchRepository;
import com.chipin.chipin.repository.TreePlantingSettingRepository;
import com.chipin.chipin.repository.TrustEventRepository;
import com.chipin.chipin.repository.TrustScoreRepository;
import com.chipin.chipin.repository.WeeklyRewardRepository;
import com.chipin.chipin.service.AnomalyFinding;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.PlantingBurstRule;
import com.chipin.chipin.service.PlantingFasterThanEarningRule;
import com.chipin.chipin.service.RuleContext;
import com.chipin.chipin.service.TreeLeaderboard;
import com.chipin.chipin.service.TreePlantingService;
import com.chipin.chipin.service.TreePlantingSettings;
import com.chipin.chipin.service.TrustPolicy;
import com.chipin.chipin.service.TrustService;
import com.chipin.chipin.service.WeeklyTreeSettlement;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Feature 19 tests: weekly settlement, settings, leaderboard and anomaly rules.
// Repositories are in-memory stand-ins, except the trust and reward repositories, which are mocks.
class TreeSettlementTest {

    private static final String GROUP = "group_01";
    private static final List<String> MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");
    // A past week, starting on a Monday. Settlement works on any week that has ended.
    private static final LocalDate WEEK = LocalDate.of(2026, 12, 7);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 12, 0);
    private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 14, 9, 0);

    // Trust ledger, built the same way as TrustServiceTest.
    private final Map<String, TrustScore> scores = new HashMap<>();
    private final List<TrustEvent> events = new ArrayList<>();
    private final TrustScoreRepository scoreRepo = mock(TrustScoreRepository.class);
    private final TrustEventRepository eventRepo = mock(TrustEventRepository.class);

    // Reward rows, mocked because InMemoryRepository has no saveAndFlush.
    private final Map<String, WeeklyReward> rewards = new HashMap<>();
    private final WeeklyRewardRepository rewardRepo = mock(WeeklyRewardRepository.class);

    // Trees, batches, credits and settings, in memory.
    private final PlantedTreeRepository treeRepo = InMemoryRepository.create(PlantedTreeRepository.class);
    private final PlantingBatchRepository batchRepo = InMemoryRepository.create(PlantingBatchRepository.class);
    private final CreditTransactionRepository creditRepo = InMemoryRepository.create(CreditTransactionRepository.class);
    private final TreePlantingSettingRepository settingRepo =
            InMemoryRepository.create(TreePlantingSettingRepository.class);

    private final TrustService trust;
    private final TreePlantingSettings settings;
    private final TreePlantingService planting;
    private final TreeLeaderboard leaderboard;
    private final WeeklyTreeSettlement settlement;

    TreeSettlementTest() {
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
        when(eventRepo.save(any(TrustEvent.class))).thenAnswer(inv -> {
            TrustEvent e = inv.getArgument(0);
            e.setId((long) events.size() + 1);
            events.add(e);
            return e;
        });

        when(rewardRepo.findByGroupIdAndWeekStart(anyString(), any(LocalDate.class)))
                .thenAnswer(inv -> Optional.ofNullable(rewards.get(key(inv.getArgument(0), inv.getArgument(1)))));
        when(rewardRepo.saveAndFlush(any(WeeklyReward.class))).thenAnswer(inv -> {
            WeeklyReward r = inv.getArgument(0);
            if (r.getId() == null) {
                r.setId((long) rewards.size() + 1);
            }
            rewards.put(key(r.getGroupId(), r.getWeekStart()), r);
            return r;
        });

        trust = new TrustService(scoreRepo, eventRepo, new TrustPolicy(40, 75), MEMBERS);
        settings = new TreePlantingSettings(settingRepo);
        planting = new TreePlantingService(treeRepo, batchRepo, new GreenCreditService(creditRepo), settings, null);
        leaderboard = new TreeLeaderboard(planting);
        settlement = new WeeklyTreeSettlement(rewardRepo, planting, settings, trust, leaderboard);
    }

    // ---------- Helpers ----------

    private static String key(Object group, Object week) {
        return group + "|" + week;
    }

    // Saves tree rows for a given week, as if they had been planted then.
    private void trees(String user, LocalDate week, int count) {
        for (int i = 0; i < count; i++) {
            PlantedTree t = new PlantedTree();
            t.setUserId(user);
            t.setGroupId(GROUP);
            t.setCreditsSpent(10);
            t.setPlantedAt(week.atStartOfDay());
            t.setWeekStart(week);
            t.setSourceBatchId(1L);
            treeRepo.save(t);
        }
    }

    private PlantingBatch batch(String user, LocalDateTime when, int creditsSpent) {
        PlantingBatch b = new PlantingBatch();
        b.setUserId(user);
        b.setGroupId(GROUP);
        b.setTrees(1);
        b.setCreditsSpent(creditsSpent);
        b.setPlantedAt(when);
        b.setWeekStart(LocalDate.of(2026, 12, 14));
        return batchRepo.save(b);
    }

    private void credit(String user, String amount, LocalDateTime when) {
        CreditTransaction t = new CreditTransaction();
        t.setUserId(user);
        t.setAmount(new BigDecimal(amount));
        t.setReason("QUIZ_CORRECT");
        t.setCreatedAt(when);
        creditRepo.save(t);
    }

    private RuleContext contextFor(PlantingBatch b) {
        return new RuleContext(RecordType.PLANTING_BATCH, b.getId(), GROUP, b.getPlantedAt());
    }

    // ---------- Settlement ----------

    @Test
    void aClearWinnerGetsTheRewardAndTheTrustEvent() {
        trees("Afifa", WEEK, 3);
        trees("Mufliha", WEEK, 1);

        WeeklyReward r = settlement.settle(GROUP, WEEK, MEMBERS);

        assertEquals(TreeWeekStatus.WINNER, r.getStatus());
        assertEquals("Afifa", r.getWinnerUserId());
        assertEquals(3, r.getTopTrees());
        assertEquals(5, r.getTrustPoints());
        assertEquals(1, events.size());
        assertEquals(5, events.get(0).getPoints());
        assertEquals(55, trust.scoreOf("Afifa"));
    }

    @Test
    void aTieGivesNoRewardAndNoTrustEvent() {
        trees("Afifa", WEEK, 2);
        trees("Mufliha", WEEK, 2);
        trees("Sayma", WEEK, 1);

        WeeklyReward r = settlement.settle(GROUP, WEEK, MEMBERS);

        assertEquals(TreeWeekStatus.TIE, r.getStatus());
        assertNull(r.getWinnerUserId());
        assertEquals(0, r.getTrustPoints());
        assertEquals(2, r.getTopTrees());
        assertTrue(events.isEmpty());
        assertEquals(50, trust.scoreOf("Afifa"));
    }

    @Test
    void aWeekWithNoTreesIsMarkedNoPlanting() {
        WeeklyReward r = settlement.settle(GROUP, WEEK, MEMBERS);

        assertEquals(TreeWeekStatus.NO_PLANTING, r.getStatus());
        assertNull(r.getWinnerUserId());
        assertEquals(0, r.getTopTrees());
        assertEquals(0, r.getTrustPoints());
        assertTrue(events.isEmpty());
    }

    @Test
    void settlingTheSameWeekTwiceReturnsTheStoredResultAndPaysNothingExtra() {
        trees("Afifa", WEEK, 3);

        WeeklyReward first = settlement.settle(GROUP, WEEK, MEMBERS);
        WeeklyReward second = settlement.settle(GROUP, WEEK, MEMBERS);

        assertSame(first, second);
        assertEquals(1, events.size());
        assertEquals(55, trust.scoreOf("Afifa"));
        assertTrue(settlement.isSettled(GROUP, WEEK));
    }

    @Test
    void aWeekIsNotSettledUntilItIsSettled() {
        assertFalse(settlement.isSettled(GROUP, WEEK));
    }

    // ---------- Settings ----------

    @Test
    void changingTheRewardLaterDoesNotAlterARewardAlreadyPaid() {
        trees("Afifa", WEEK, 3);
        WeeklyReward paidBefore = settlement.settle(GROUP, WEEK, MEMBERS);
        assertEquals(5, paidBefore.getTrustPoints());

        settings.change(TreePlantingSettings.WEEKLY_WINNER_TRUST_REWARD, 9);

        trees("Musarrat", WEEK.minusWeeks(1), 2);
        WeeklyReward paidAfter = settlement.settle(GROUP, WEEK.minusWeeks(1), MEMBERS);

        assertEquals(9, paidAfter.getTrustPoints());
        assertEquals(5, rewards.get(key(GROUP, WEEK)).getTrustPoints());
        assertEquals(5, events.get(0).getPoints());
        assertEquals(9, events.get(1).getPoints());
    }

    // ---------- Leaderboard ----------

    @Test
    void leaderboardCountsMatchTheStoredTreesAndListsZeroTreeMembers() {
        trees("Afifa", WEEK, 2);
        trees("Musarrat", WEEK.minusWeeks(1), 3); // another week, must not be counted

        List<TreeLeaderboard.Row> rows = leaderboard.forWeek(GROUP, WEEK, MEMBERS);

        assertEquals(4, rows.size());
        assertEquals("Afifa", rows.get(0).userId());
        assertEquals(2, rows.get(0).trees());
        assertEquals("Sayma", rows.get(3).userId());
        assertEquals(0, rows.get(3).trees());
        int total = rows.stream().mapToInt(TreeLeaderboard.Row::trees).sum();
        assertEquals(2, total);
        assertEquals(2, planting.treesThisWeek("Afifa", WEEK));
    }

    // ---------- Anomaly rules ----------

    @Test
    void burstRuleFlagsOnlyTheBatchThatCrossesTheLimit() {
        PlantingBurstRule rule = new PlantingBurstRule(batchRepo);
        List<PlantingBatch> seven = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            seven.add(batch("Afifa", BASE.plusMinutes(i), 10));
        }

        int flagged = 0;
        Long flaggedId = null;
        for (PlantingBatch b : seven) {
            Optional<AnomalyFinding> f = rule.evaluate(contextFor(b), new BigDecimal("5"));
            if (f.isPresent()) {
                flagged++;
                flaggedId = b.getId();
            }
        }

        assertEquals(1, flagged);
        assertEquals(seven.get(5).getId(), flaggedId); // the sixth batch takes the count above 5
    }

    @Test
    void burstRuleIgnoresBatchesSpreadOutOverTime() {
        PlantingBurstRule rule = new PlantingBurstRule(batchRepo);
        for (int i = 0; i < 6; i++) {
            PlantingBatch b = batch("Mufliha", BASE.plusMinutes(20L * i), 10);
            assertTrue(rule.evaluate(contextFor(b), new BigDecimal("5")).isEmpty());
        }
    }

    @Test
    void earnRuleFlagsSpendingMoreThanWasEarnedInTheDay() {
        PlantingFasterThanEarningRule rule = new PlantingFasterThanEarningRule(batchRepo, creditRepo);
        credit("Sayma", "10", NOW.minusHours(2));     // earned, inside 24 hours
        credit("Sayma", "50", NOW.minusHours(30));    // earned, but outside 24 hours
        credit("Sayma", "-8", NOW.minusHours(1));     // spending, not earning
        PlantingBatch b = batch("Sayma", NOW, 30);

        Optional<AnomalyFinding> f = rule.evaluate(contextFor(b), new BigDecimal("1"));

        assertTrue(f.isPresent());
        assertEquals("Sayma", f.get().subjectUserId());
        assertTrue(f.get().reason().contains("10"));
    }

    @Test
    void spendingNoMoreThanWasEarnedIsNotFlagged() {
        PlantingFasterThanEarningRule rule = new PlantingFasterThanEarningRule(batchRepo, creditRepo);
        credit("Sayma", "10", NOW.minusHours(2));
        PlantingBatch b = batch("Sayma", NOW, 10); // equal to what was earned, so not flagged

        assertTrue(rule.evaluate(contextFor(b), new BigDecimal("1")).isEmpty());
    }
}