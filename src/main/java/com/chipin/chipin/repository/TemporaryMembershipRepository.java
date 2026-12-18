package com.chipin.chipin.repository;

import com.chipin.chipin.model.TemporaryMembership;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TemporaryMembershipRepository extends JpaRepository<TemporaryMembership, Long> {
    List<TemporaryMembership> findByGroupIdOrderByIdDesc(String groupId);
}