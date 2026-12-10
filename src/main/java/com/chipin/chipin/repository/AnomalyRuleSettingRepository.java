package com.chipin.chipin.repository;

import com.chipin.chipin.model.AnomalyRuleSetting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnomalyRuleSettingRepository extends JpaRepository<AnomalyRuleSetting, Long> {
    List<AnomalyRuleSetting> findByRuleName(String ruleName);
}