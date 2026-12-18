package com.chipin.chipin.controller;

import com.chipin.chipin.model.TreeWeekStatus;
import com.chipin.chipin.model.WeeklyReward;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.TreeLeaderboard;
import com.chipin.chipin.service.TreePlantingService;
import com.chipin.chipin.service.TreePlantingSettings;
import com.chipin.chipin.service.TreeWeek;
import com.chipin.chipin.repository.WeeklyRewardRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Controller
@RequestMapping("/forest")
public class ForestController {

    private static final String GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");
    private static final int HISTORY_WEEKS = 4;

    private final TreePlantingService plantingService;
    private final TreePlantingSettings settings;
    private final GreenCreditService creditService;
    private final TreeLeaderboard leaderboard;
    private final WeeklyRewardRepository rewardRepository;

    public ForestController(TreePlantingService plantingService, TreePlantingSettings settings,
                            GreenCreditService creditService, TreeLeaderboard leaderboard,
                            WeeklyRewardRepository rewardRepository) {
        this.plantingService = plantingService;
        this.settings = settings;
        this.creditService = creditService;
        this.leaderboard = leaderboard;
        this.rewardRepository = rewardRepository;
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "Mufliha") String currentUser, Model model) {
        LocalDate week = TreeWeek.currentWeekStart();
        int perTree = settings.currentInt(TreePlantingSettings.CREDITS_PER_TREE);
        int cap = settings.currentInt(TreePlantingSettings.MAX_TREES_PER_MEMBER_PER_WEEK);
        int plantedThisWeek = plantingService.treesThisWeek(currentUser, week);

        List<PastWeek> history = new ArrayList<>();
        for (int i = 1; i <= HISTORY_WEEKS; i++) {
            LocalDate past = week.minusWeeks(i);
            history.add(PastWeek.of(past, rewardRepository.findByGroupIdAndWeekStart(GROUP_ID, past).orElse(null)));
        }

        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        model.addAttribute("balance", creditService.balanceOf(currentUser));
        model.addAttribute("perTree", perTree);
        model.addAttribute("weeklyCap", cap);
        model.addAttribute("treesThisWeek", plantedThisWeek);
        model.addAttribute("treesEver", plantingService.treesEver(currentUser));
        model.addAttribute("roomThisWeek", Math.max(0, cap - plantedThisWeek));
        model.addAttribute("weekStart", week);
        model.addAttribute("leaderboard", leaderboard.forWeek(GROUP_ID, week, DEMO_MEMBERS));
        model.addAttribute("history", history);
        return "forest";
    }

    @PostMapping("/plant")
    public String plant(@RequestParam String currentUser,
                        @RequestParam int count,
                        RedirectAttributes redirectAttributes) {
        try {
            var batch = plantingService.plant(GROUP_ID, currentUser, count);
            redirectAttributes.addFlashAttribute("successMessage",
                    "Planted " + batch.getTrees() + (batch.getTrees() == 1 ? " tree" : " trees")
                            + " for " + batch.getCreditsSpent() + " credits. Trees are permanent.");
        } catch (RuntimeException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/forest?currentUser=" + currentUser;
    }

    // What one past week shows on the page.
    public record PastWeek(LocalDate weekStart, String statusText, String winner, int topTrees) {
        static PastWeek of(LocalDate week, WeeklyReward reward) {
            if (reward == null) {
                return new PastWeek(week, "Not settled yet", "", 0);
            }
            return switch (reward.getStatus()) {
                case WINNER -> new PastWeek(week, "Winner", reward.getWinnerUserId(), reward.getTopTrees());
                case TIE -> new PastWeek(week, "Tie, no reward", "", reward.getTopTrees());
                case NO_PLANTING -> new PastWeek(week, "No planting this week", "", 0);
            };
        }
    }
}