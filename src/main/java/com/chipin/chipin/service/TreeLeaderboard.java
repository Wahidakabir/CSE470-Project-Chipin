package com.chipin.chipin.service;

import com.chipin.chipin.model.PlantedTree;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Counts each member's trees for one week. Members with zero trees are included.
@Service
public class TreeLeaderboard {

    public record Row(String userId, int trees) {}

    private final TreePlantingService plantingService;

    public TreeLeaderboard(TreePlantingService plantingService) {
        this.plantingService = plantingService;
    }

    // Sorted by trees, highest first. Ties are ordered by name so the display is stable.
    public List<Row> forWeek(String groupId, LocalDate weekStart, List<String> members) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String m : members) {
            counts.put(m, 0);
        }
        for (PlantedTree t : plantingService.treesInGroupWeek(groupId, weekStart)) {
            counts.merge(t.getUserId(), 1, Integer::sum);
        }
        List<Row> rows = new ArrayList<>();
        counts.forEach((user, trees) -> rows.add(new Row(user, trees)));
        rows.sort((a, b) -> {
            int byTrees = Integer.compare(b.trees(), a.trees());
            return byTrees != 0 ? byTrees : a.userId().compareToIgnoreCase(b.userId());
        });
        return rows;
    }

    // The number of trees the top member planted, or 0 if nobody planted.
    public int topTrees(List<Row> rows) {
        return rows.isEmpty() ? 0 : rows.get(0).trees();
    }
}
