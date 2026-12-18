package com.chipin.chipin.repository;

import com.chipin.chipin.model.TreePlantingSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TreePlantingSettingRepository extends JpaRepository<TreePlantingSetting, Long> {
    List<TreePlantingSetting> findBySettingKey(String settingKey);
}