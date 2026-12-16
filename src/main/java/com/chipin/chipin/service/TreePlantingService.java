package com.chipin.chipin.service;

import com.chipin.chipin.service.RuleContext;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.service.AnomalyEngine;
import com.chipin.chipin.model.CreditTransaction;
import com.chipin.chipin.model.PlantedTree;
import com.chipin.chipin.model.PlantingBatch;
import com.chipin.chipin.repository.PlantedTreeRepository;
import com.chipin.chipin.repository.PlantingBatchRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

// Plants trees from green credits. Trees are permanent and credits are never refunded.
@Service
public class TreePlantingService {

    private final PlantedTreeRepository treeRepository;
    private final PlantingBatchRepository batchRepository;
    private final GreenCreditService creditService;
    private final TreePlantingSettings settings;
    private final AnomalyEngine anomalyEngine;

    // One lock object per member, so two rapid requests from the same member run one after the other.
    private final ConcurrentHashMap<String, Object> memberLocks = new ConcurrentHashMap<>();

    public TreePlantingService(PlantedTreeRepository treeRepository,
                               PlantingBatchRepository batchRepository,
                               GreenCreditService creditService,
                               TreePlantingSettings settings,
                               AnomalyEngine anomalyEngine) {
        this.treeRepository = treeRepository;
        this.batchRepository = batchRepository;
        this.creditService = creditService;
        this.settings = settings;
        this.anomalyEngine = anomalyEngine;
    }

    // Plants `count` trees for a member this week. Returns the batch that was saved.
    @Transactional
    public PlantingBatch plant(String groupId, String userId, int count) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("Choose a member.");
        }
        if (groupId == null || groupId.isBlank()) {
            throw new IllegalArgumentException("Group is missing.");
        }
        if (count <= 0) {
            throw new IllegalArgumentException("Choose at least one tree.");
        }
        String member = userId.trim();
        int perTree = settings.currentInt(TreePlantingSettings.CREDITS_PER_TREE);
        int weeklyCap = settings.currentInt(TreePlantingSettings.MAX_TREES_PER_MEMBER_PER_WEEK);
        int cost = Math.multiplyExact(count, perTree);
        LocalDate week = TreeWeek.currentWeekStart();

        synchronized (memberLocks.computeIfAbsent(member, k -> new Object())) {
            int plantedThisWeek = treeRepository.findByUserIdAndWeekStart(member, week).size();
            if (plantedThisWeek + count > weeklyCap) {
                throw new IllegalStateException("You can plant up to " + weeklyCap + " trees a week. You have "
                        + plantedThisWeek + " this week, so you can plant "
                        + Math.max(0, weeklyCap - plantedThisWeek) + " more.");
            }
            // Refuses with a clear message if the balance is too low. Nothing is saved before this line.
            creditService.spend(member, BigDecimal.valueOf(cost), "TREE_PLANTING");

            PlantingBatch batch = new PlantingBatch();
            batch.setUserId(member);
            batch.setGroupId(groupId.trim());
            batch.setTrees(count);
            batch.setCreditsSpent(cost);
            batch.setPlantedAt(LocalDateTime.now());
            batch.setWeekStart(week);
            PlantingBatch savedBatch = batchRepository.save(batch);
            // Anomaly checks run inside their own transaction, so a check failure never undoes the planting.
            try {
                if (anomalyEngine != null) {
                    anomalyEngine.runFor(new RuleContext(RecordType.PLANTING_BATCH, savedBatch.getId(),
                            savedBatch.getGroupId(), LocalDateTime.now()));
                }
            } catch (RuntimeException e) {
                // The engine logs rule failures itself. A planting is never undone by an anomaly check.
            }   
            List<PlantedTree> trees = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                PlantedTree tree = new PlantedTree();
                tree.setUserId(member);
                tree.setGroupId(groupId.trim());
                tree.setCreditsSpent(perTree);
                tree.setPlantedAt(savedBatch.getPlantedAt());
                tree.setWeekStart(week);
                tree.setSourceBatchId(savedBatch.getId());
                trees.add(tree);
            }
            treeRepository.saveAll(trees);
            return savedBatch;
        }
    }

    // Trees a member planted in the given week.
    public int treesThisWeek(String userId, LocalDate weekStart) {
        return treeRepository.findByUserIdAndWeekStart(userId, weekStart).size();
    }

    public int treesEver(String userId) {
        return treeRepository.findByUserId(userId).size();
    }

    // Plants for a whole week, for the leaderboard and the anomaly rules.
    public List<PlantedTree> treesInGroupWeek(String groupId, LocalDate weekStart) {
        return treeRepository.findByGroupIdAndWeekStart(groupId, weekStart);
    }
    public java.util.List<PlantedTree> plantingsOf(String userId) {
        return treeRepository.findByUserId(userId);
    }
}
