package com.chipin.chipin.repository;

import com.chipin.chipin.model.InstallmentPlan;
import com.chipin.chipin.model.InstallmentPlanStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface InstallmentPlanRepository extends JpaRepository<InstallmentPlan, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM InstallmentPlan p WHERE p.id = :id")
    Optional<InstallmentPlan> findByIdForUpdate(@Param("id") Long id);

    List<InstallmentPlan> findByGroupIdOrderByCreatedAtDesc(String groupId);

    List<InstallmentPlan> findByGroupIdAndStatus(String groupId, InstallmentPlanStatus status);

    List<InstallmentPlan> findByStatus(InstallmentPlanStatus status);

    boolean existsByActivePlanKey(String activePlanKey);

    Optional<InstallmentPlan> findByActivePlanKey(String activePlanKey);

    @Query("SELECT CASE WHEN COUNT(p) > 0 THEN true ELSE false END FROM InstallmentPlan p " +
           "WHERE LOWER(TRIM(p.groupId)) = LOWER(TRIM(:groupId)) " +
           "AND LOWER(TRIM(p.fromUserId)) = LOWER(TRIM(:fromUserId)) " +
           "AND LOWER(TRIM(p.toUserId)) = LOWER(TRIM(:toUserId)) " +
           "AND p.status IN (:statuses)")
    boolean existsActivePlanNormalized(@Param("groupId") String groupId,
                                       @Param("fromUserId") String fromUserId,
                                       @Param("toUserId") String toUserId,
                                       @Param("statuses") Collection<InstallmentPlanStatus> statuses);
}
