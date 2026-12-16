package com.chipin.chipin.service;

import com.chipin.chipin.model.PlantedTree;
import com.chipin.chipin.model.TrustEventType;
import com.chipin.chipin.model.TreeWeekStatus;
import com.chipin.chipin.model.WeeklyReward;
import com.chipin.chipin.repository.WeeklyRewardRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

// Settles one finished week: finds the winner, pays the trust reward once, and records the outcome.
@Service
public class WeeklyTreeSettlement {

    private final WeeklyRewardRepository rewardRepository;
    private final TreePlantingService plantingService;
    private final TreePlantingSettings settings;
    private final TrustService trustService;
    private final TreeLeaderboard leaderboard;

    public WeeklyTreeSettlement(WeeklyRewardRepository rewardRepository,
                                TreePlantingService plantingService,
                                TreePlantingSettings settings,
                                TrustService trustService,
                                TreeLeaderboard leaderboard) {
        this.rewardRepository = rewardRepository;
        this.plantingService = plantingService;
        this.settings = settings;
        this.trustService = trustService;
        this.leaderboard = leaderboard;
    }

    // Settles one week for one group. Returns the stored outcome. Running it again changes nothing.
    @Transactional
    public WeeklyReward settle(String groupId, LocalDate weekStart, List<String> members) {
        var existing = rewardRepository.findByGroupIdAndWeekStart(groupId, weekStart);
        if (existing.isPresent()) {
            return existing.get();
        }

        List<TreeLeaderboard.Row> rows = leaderboard.forWeek(groupId, weekStart, members);
        int top = leaderboard.topTrees(rows);

        WeeklyReward reward = new WeeklyReward();
        reward.setGroupId(groupId);
        reward.setWeekStart(weekStart);
        reward.setTopTrees(top);
        reward.setSettledAt(LocalDateTime.now());

        if (top == 0) {
            reward.setStatus(TreeWeekStatus.NO_PLANTING);
            reward.setTrustPoints(0);
        } else {
            long atTop = rows.stream().filter(r -> r.trees() == top).count();
            if (atTop > 1) {
                reward.setStatus(TreeWeekStatus.TIE);
                reward.setTrustPoints(0);
            } else {
                String winner = rows.get(0).userId();
                int points = settings.currentInt(TreePlantingSettings.WEEKLY_WINNER_TRUST_REWARD);
                reward.setStatus(TreeWeekStatus.WINNER);
                reward.setWinnerUserId(winner);
                reward.setTrustPoints(points);
                // The reward is the trust event. Its key is unique per group and week, so it is paid once.
                trustService.recordWeightedEvent(groupId, winner, TrustEventType.WEEKLY_TREE_WINNER, points,
                        "Most trees planted in the week starting " + weekStart + " (" + top + " trees)",
                        "WEEKLY_TREE_WINNER:" + groupId, weekStart.toEpochDay());
            }
        }

        try {
            return rewardRepository.saveAndFlush(reward);
        } catch (DataIntegrityViolationException e) {
            // Another run settled this week first. Return that outcome instead of failing.
            return rewardRepository.findByGroupIdAndWeekStart(groupId, weekStart).orElseThrow(() -> e);
        }
    }

    // Returns true if this week's outcome is already stored.
    public boolean isSettled(String groupId, LocalDate weekStart) {
        return rewardRepository.findByGroupIdAndWeekStart(groupId, weekStart).isPresent();
    }

    public List<PlantedTree> treesFor(String groupId, LocalDate weekStart) {
        return plantingService.treesInGroupWeek(groupId, weekStart);
    }
}