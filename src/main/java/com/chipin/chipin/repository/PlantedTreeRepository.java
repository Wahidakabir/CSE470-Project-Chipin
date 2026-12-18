package com.chipin.chipin.repository;

import com.chipin.chipin.model.PlantedTree;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface PlantedTreeRepository extends JpaRepository<PlantedTree, Long> {
    List<PlantedTree> findByUserId(String userId);
    List<PlantedTree> findByUserIdAndWeekStart(String userId, LocalDate weekStart);
    List<PlantedTree> findByGroupIdAndWeekStart(String groupId, LocalDate weekStart);
}
