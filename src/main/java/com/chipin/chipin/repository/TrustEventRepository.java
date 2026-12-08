package com.chipin.chipin.repository;

import com.chipin.chipin.model.TrustEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface TrustEventRepository extends JpaRepository<TrustEvent, Long> {
    List<TrustEvent> findByUserIdOrderByIdDesc(String userId);
    Optional<TrustEvent> findByIdempotencyKey(String idempotencyKey);
}