package com.chipin.chipin.repository;

import com.chipin.chipin.model.DebtReminder;
import com.chipin.chipin.model.ReminderDeliveryStatus;
import com.chipin.chipin.model.ReminderTargetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface DebtReminderRepository extends JpaRepository<DebtReminder, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM DebtReminder r WHERE r.id = :id")
    Optional<DebtReminder> findByIdForUpdate(@Param("id") Long id);

    boolean existsByIdempotencyKey(String idempotencyKey);

    Optional<DebtReminder> findByIdempotencyKey(String idempotencyKey);

    List<DebtReminder> findByTargetTypeAndTargetIdAndDueDateSnapshotOrderByCreatedAtDescIdDesc(
            ReminderTargetType targetType, Long targetId, LocalDate dueDateSnapshot);

    List<DebtReminder> findByGroupIdOrderByCreatedAtDescIdDesc(String groupId);

    List<DebtReminder> findByGroupIdAndDebtorUserIdOrderByCreatedAtDescIdDesc(String groupId, String debtorUserId);

    List<DebtReminder> findByGroupIdAndDebtorUserIdAndDeliveryStatusOrderByCreatedAtDescIdDesc(
            String groupId, String debtorUserId, ReminderDeliveryStatus deliveryStatus);
}
