package com.chipin.chipin.repository;

import com.chipin.chipin.model.PlannerScenario;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PlannerScenarioRepository extends JpaRepository<PlannerScenario, Long> {
    List<PlannerScenario> findByOwnerUserIdOrderByIdDesc(String ownerUserId);
}