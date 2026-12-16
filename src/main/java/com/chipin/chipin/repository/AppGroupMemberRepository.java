package com.chipin.chipin.repository;

import com.chipin.chipin.model.AppGroupMember;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AppGroupMemberRepository extends JpaRepository<AppGroupMember, Long> {
    List<AppGroupMember> findByMemberUsernameIgnoreCase(String memberUsername);
    List<AppGroupMember> findByGroupIdOrderByIdAsc(Long groupId);
    boolean existsByGroupIdAndMemberUsernameIgnoreCase(Long groupId, String memberUsername);
}