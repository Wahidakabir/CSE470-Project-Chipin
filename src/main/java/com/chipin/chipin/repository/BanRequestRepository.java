package com.chipin.chipin.repository;

import com.chipin.chipin.model.BanRequest;
import com.chipin.chipin.model.BanRequestStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface BanRequestRepository extends JpaRepository<BanRequest, Long> {
    List<BanRequest> findByUserIdAndStatus(String userId, BanRequestStatus status);
    List<BanRequest> findByStatus(BanRequestStatus status);
}