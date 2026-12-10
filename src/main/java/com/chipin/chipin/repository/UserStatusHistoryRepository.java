package com.chipin.chipin.repository;

import com.chipin.chipin.model.UserStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface UserStatusHistoryRepository extends JpaRepository<UserStatusHistory, Long> {
    List<UserStatusHistory> findByUserIdOrderByIdDesc(String userId);
}