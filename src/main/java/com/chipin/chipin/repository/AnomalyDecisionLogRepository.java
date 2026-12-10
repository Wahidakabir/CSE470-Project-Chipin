package com.chipin.chipin.repository;

import com.chipin.chipin.model.AnomalyDecisionLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AnomalyDecisionLogRepository extends JpaRepository<AnomalyDecisionLog, Long> {
}