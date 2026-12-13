package com.chipin.chipin.repository;

import com.chipin.chipin.model.DebtDueDate;
import com.chipin.chipin.model.DueDateStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DebtDueDateRepository extends JpaRepository<DebtDueDate, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DebtDueDate d WHERE d.id = :id")
    Optional<DebtDueDate> findByIdForUpdate(@Param("id") Long id);

    Optional<DebtDueDate> findByActivePairKey(String activePairKey);

    List<DebtDueDate> findByGroupIdAndStatusOrderByDueDateAsc(String groupId, DueDateStatus status);

    List<DebtDueDate> findByGroupIdOrderByUpdatedAtDesc(String groupId);

    List<DebtDueDate> findByStatus(DueDateStatus status);
}
