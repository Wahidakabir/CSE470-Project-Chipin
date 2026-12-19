package com.chipin.chipin.service;

import com.chipin.chipin.model.PlantedTree;
import com.chipin.chipin.model.PlantingBatch;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.repository.PlantedTreeRepository;
import com.chipin.chipin.repository.PlantingBatchRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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

    // Optional, so tests that build the service by hand run without a database.
    @Autowired(required = false)
    private PlatformTransactionManager txManager;

    // One lock per member. The lock is held for the WHOLE transaction (start to commit),
    // so a second request from the same member only starts after the first is saved.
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
        final String member = userId.trim();
        final String group = groupId.trim();
        final int perTree = settings.currentInt(TreePlantingSettings.CREDITS_PER_TREE);
        final int weeklyCap = settings.currentInt(TreePlantingSettings.MAX_TREES_PER_MEMBER_PER_WEEK);
        final int cost = Math.multiplyExact(count, perTree);
        final LocalDate week = TreeWeek.currentWeekStart();

        PlantingBatch saved;
        synchronized (memberLocks.computeIfAbsent(member, k -> new Object())) {
            saved = (txManager == null)
                    ? save(group, member, count, perTree, weeklyCap, cost, week)
                    : new TransactionTemplate(txManager)
                            .execute(status -> save(group, member, count, perTree, weeklyCap, cost, week));
        }

        // After the commit. A failing check never undoes a planting.
        try {
            if (anomalyEngine != null) {
                anomalyEngine.runFor(new RuleContext(RecordType.PLANTING_BATCH, saved.getId(),
                        saved.getGroupId(), LocalDateTime.now()));
            }
        } catch (RuntimeException e) {
            // The engine logs rule failures itself.
        }
        return saved;
    }

    private PlantingBatch save(String group, String member, int count, int perTree,
                               int weeklyCap, int cost, LocalDate week) {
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
        batch.setGroupId(group);
        batch.setTrees(count);
        batch.setCreditsSpent(cost);
        batch.setPlantedAt(LocalDateTime.now());
        batch.setWeekStart(week);
        PlantingBatch savedBatch = batchRepository.save(batch);

        List<PlantedTree> trees = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            PlantedTree tree = new PlantedTree();
            tree.setUserId(member);
            tree.setGroupId(group);
            tree.setCreditsSpent(perTree);
            tree.setPlantedAt(savedBatch.getPlantedAt());
            tree.setWeekStart(week);
            tree.setSourceBatchId(savedBatch.getId());
            trees.add(tree);
        }
        treeRepository.saveAll(trees);
        return savedBatch;
    }

    public int treesThisWeek(String userId, LocalDate weekStart) {
        return treeRepository.findByUserIdAndWeekStart(userId, weekStart).size();
    }

    public int treesEver(String userId) {
        return treeRepository.findByUserId(userId).size();
    }

    public List<PlantedTree> treesInGroupWeek(String groupId, LocalDate weekStart) {
        return treeRepository.findByGroupIdAndWeekStart(groupId, weekStart);
    }

    public List<PlantedTree> plantingsOf(String userId) {
        return treeRepository.findByUserId(userId);
    }
}