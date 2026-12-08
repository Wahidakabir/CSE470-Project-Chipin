package com.chipin.chipin.repository;

import com.chipin.chipin.model.TrustScore;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface TrustScoreRepository extends JpaRepository<TrustScore, Long> {

    Optional<TrustScore> findByUserId(String userId);

    // Locks the member's row until the transaction ends, so two events cannot update it at once.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM TrustScore s WHERE s.userId = :userId")
    Optional<TrustScore> findByUserIdForUpdate(@Param("userId") String userId);
}