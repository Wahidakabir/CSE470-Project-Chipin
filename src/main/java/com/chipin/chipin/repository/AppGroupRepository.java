package com.chipin.chipin.repository;

import com.chipin.chipin.model.AppGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface AppGroupRepository extends JpaRepository<AppGroup, Long> {
    Optional<AppGroup> findByWorkspaceKey(String workspaceKey);
    List<AppGroup> findByIdInOrderByIdDesc(List<Long> ids);
}