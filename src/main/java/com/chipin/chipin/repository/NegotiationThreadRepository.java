package com.chipin.chipin.repository;

import com.chipin.chipin.model.NegotiationThread;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface NegotiationThreadRepository extends JpaRepository<NegotiationThread, Long> {
    List<NegotiationThread> findByGroupIdOrderByIdDesc(String groupId);
}