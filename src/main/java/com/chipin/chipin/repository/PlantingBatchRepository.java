package com.chipin.chipin.repository;

import com.chipin.chipin.model.PlantingBatch;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface PlantingBatchRepository extends JpaRepository<PlantingBatch, Long> {
    List<PlantingBatch> findByUserId(String userId);
}