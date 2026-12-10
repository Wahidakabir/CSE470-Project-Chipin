package com.chipin.chipin.repository;

import com.chipin.chipin.model.AnomalyFlag;
import com.chipin.chipin.model.AnomalyStatus;
import com.chipin.chipin.model.RecordType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AnomalyFlagRepository extends JpaRepository<AnomalyFlag, Long> {
    Optional<AnomalyFlag> findByRuleNameAndRecordTypeAndRecordId(String ruleName, RecordType recordType, Long recordId);
    List<AnomalyFlag> findByStatusOrderByCreatedAtDesc(AnomalyStatus status);
    List<AnomalyFlag> findByStatus(AnomalyStatus status);
}