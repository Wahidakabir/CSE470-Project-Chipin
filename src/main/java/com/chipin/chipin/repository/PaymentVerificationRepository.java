package com.chipin.chipin.repository;

import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.VerificationStatus;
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
public interface PaymentVerificationRepository extends JpaRepository<PaymentVerification, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT v FROM PaymentVerification v WHERE v.id = :id")
    Optional<PaymentVerification> findByIdForUpdate(@Param("id") Long id);

    List<PaymentVerification> findByGroupIdOrderByCreatedAtDesc(String groupId);

    List<PaymentVerification> findByGroupIdAndToUserIdAndStatus(String groupId, String toUserId, VerificationStatus status);

    @Query("SELECT v FROM PaymentVerification v " +
           "WHERE LOWER(TRIM(v.groupId)) = LOWER(TRIM(:groupId)) " +
           "AND LOWER(TRIM(v.toUserId)) = LOWER(TRIM(:toUserId)) " +
           "AND v.status = :status " +
           "ORDER BY v.createdAt DESC")
    List<PaymentVerification> findByGroupIdAndToUserIdIgnoreCaseAndStatusOrderByCreatedAtDesc(
            @Param("groupId") String groupId,
            @Param("toUserId") String toUserId,
            @Param("status") VerificationStatus status);

    List<PaymentVerification> findByGroupIdAndFromUserIdOrderByCreatedAtDesc(String groupId, String fromUserId);

    @Query("SELECT v FROM PaymentVerification v " +
           "WHERE LOWER(TRIM(v.groupId)) = LOWER(TRIM(:groupId)) " +
           "AND LOWER(TRIM(v.fromUserId)) = LOWER(TRIM(:fromUserId)) " +
           "ORDER BY v.createdAt DESC")
    List<PaymentVerification> findByGroupIdAndFromUserIdIgnoreCaseOrderByCreatedAtDesc(
            @Param("groupId") String groupId,
            @Param("fromUserId") String fromUserId);

    List<PaymentVerification> findByGroupIdAndStatus(String groupId, VerificationStatus status);

    List<PaymentVerification> findByGroupIdAndStatusIn(String groupId, Collection<VerificationStatus> statuses);

    List<PaymentVerification> findByFileSha256(String fileSha256);
    
    boolean existsByGroupIdAndFromUserIdAndToUserIdAndStatusIn(
            String groupId, String fromUserId, String toUserId, Collection<VerificationStatus> statuses);

    @Query("SELECT CASE WHEN COUNT(v) > 0 THEN true ELSE false END FROM PaymentVerification v " +
           "WHERE LOWER(TRIM(v.groupId)) = LOWER(TRIM(:groupId)) " +
           "AND LOWER(TRIM(v.fromUserId)) = LOWER(TRIM(:fromUserId)) " +
           "AND LOWER(TRIM(v.toUserId)) = LOWER(TRIM(:toUserId)) " +
           "AND v.status IN (:statuses)")
    boolean existsActiveClaimNormalized(@Param("groupId") String groupId,
                                        @Param("fromUserId") String fromUserId,
                                        @Param("toUserId") String toUserId,
                                        @Param("statuses") Collection<VerificationStatus> statuses);

    boolean existsByActiveClaimKey(String activeClaimKey);

    Optional<PaymentVerification> findByActiveClaimKey(String activeClaimKey);

    boolean existsByLinkedSettlementId(Long linkedSettlementId);

    Optional<PaymentVerification> findByLinkedSettlementId(Long linkedSettlementId);
}
