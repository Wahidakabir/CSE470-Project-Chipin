package com.chipin.chipin.repository;

import com.chipin.chipin.model.InstallmentItemStatus;
import com.chipin.chipin.model.InstallmentScheduleItem;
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
public interface InstallmentScheduleItemRepository extends JpaRepository<InstallmentScheduleItem, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM InstallmentScheduleItem i WHERE i.id = :id")
    Optional<InstallmentScheduleItem> findByIdForUpdate(@Param("id") Long id);

    List<InstallmentScheduleItem> findByPlanIdOrderByInstallmentNumberAsc(Long planId);

    Optional<InstallmentScheduleItem> findByLinkedVerificationId(Long linkedVerificationId);

    boolean existsByLinkedSettlementId(Long linkedSettlementId);

    boolean existsBySettledVerificationId(Long settledVerificationId);

    // Feature 17: items still unpaid whose due date is before the given date.
    List<InstallmentScheduleItem> findByStatusAndDueDateBefore(InstallmentItemStatus status, LocalDate date);
}