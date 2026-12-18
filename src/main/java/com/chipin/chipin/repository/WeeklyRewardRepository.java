package com.chipin.chipin.repository;

import com.chipin.chipin.model.WeeklyReward;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.Optional;

public interface WeeklyRewardRepository extends JpaRepository<WeeklyReward, Long> {
    Optional<WeeklyReward> findByGroupIdAndWeekStart(String groupId, LocalDate weekStart);
}