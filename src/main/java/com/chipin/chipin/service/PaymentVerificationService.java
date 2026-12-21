package com.chipin.chipin.service;

import com.chipin.chipin.service.AccountStatusService;
import com.chipin.chipin.dto.DebtOverview;
import com.chipin.chipin.dto.MemberBalance;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.DebtSettlement;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.VerificationStatus;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import com.chipin.chipin.model.RecordType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.MalformedURLException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class PaymentVerificationService {

    private static final Logger log = LoggerFactory.getLogger(PaymentVerificationService.class);
    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");
    private static final long MAX_FILE_SIZE = 5 * 1024 * 1024; // 5 MB

    private final PaymentVerificationRepository verificationRepository;
    private final DebtSimplificationService debtService;
    private final VerificationAuthorizationService authService;
    private final ObjectProvider<PaymentVerificationLifecycleListener> listenerProvider;
    private final PaymentVerificationLifecycleListener directListener;
    private final Path uploadDir = Paths.get("uploads", "payment_evidence");
    // Feature 18: optional, so older constructors and tests still work. Spring fills it in.
    @Autowired(required = false)
    private AnomalyEngine anomalyEngine;
    @Autowired(required = false)
    private AccountStatusService accountStatus;
    @Autowired(required = false)
    private GroupService groupService;

    public void setGroupService(GroupService groupService) {
        this.groupService = groupService;
    }

    private List<String> resolveMembersForGroup(String groupId) {
        if (groupId == null || groupId.isBlank()) {
            return List.of();
        }
        String clean = groupId.trim();
        if (clean.equalsIgnoreCase(BillWorkspace.DEMO_GROUP_ID)) {
            return DEMO_MEMBERS;
        }
        if (clean.startsWith("grp_") && groupService != null) {
            return groupService.findByWorkspaceKey(clean)
                    .map(group -> groupService.getMembers(group.getId()).stream()
                            .map(com.chipin.chipin.model.AppGroupMember::getMemberDisplayName)
                            .toList())
                    .orElse(List.of());
        }
        return DEMO_MEMBERS;
    }

    private boolean isAuthorizedGroupAdmin(String groupId, String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        String cleanUser = userId.trim();
        if (groupId != null && groupId.startsWith("grp_") && groupService != null) {
            return groupService.findByWorkspaceKey(groupId)
                    .map(group -> {
                        String ownerUsername = group.getOwnerUsername();
                        if (ownerUsername == null) {
                            return false;
                        }
                        if (cleanUser.equalsIgnoreCase(ownerUsername)) {
                            return true;
                        }
                        return groupService.getMembers(group.getId()).stream()
                                .anyMatch(m -> ownerUsername.equalsIgnoreCase(m.getMemberUsername())
                                        && cleanUser.equalsIgnoreCase(m.getMemberDisplayName()));
                    })
                    .orElse(false);
        }
        return authService != null && authService.isAdmin(cleanUser);
    }
    public PaymentVerificationService(PaymentVerificationRepository verificationRepository,
                                      DebtSimplificationService debtService,
                                      VerificationAuthorizationService authService) {
        this(verificationRepository, debtService, authService, (ObjectProvider<PaymentVerificationLifecycleListener>) null);
    }

    public PaymentVerificationService(PaymentVerificationRepository verificationRepository,
                                      DebtSimplificationService debtService,
                                      VerificationAuthorizationService authService,
                                      PaymentVerificationLifecycleListener directListener) {
        this.verificationRepository = verificationRepository;
        this.debtService = debtService;
        this.authService = authService;
        this.listenerProvider = null;
        this.directListener = directListener;
    }

    @Autowired
    public PaymentVerificationService(PaymentVerificationRepository verificationRepository,
                                      DebtSimplificationService debtService,
                                      VerificationAuthorizationService authService,
                                      ObjectProvider<PaymentVerificationLifecycleListener> listenerProvider) {
        this.verificationRepository = verificationRepository;
        this.debtService = debtService;
        this.authService = authService;
        this.listenerProvider = listenerProvider;
        this.directListener = null;
    }

    /**
     * Submits a payment verification claim with uploaded proof of payment.
     * Enforces file magic bytes, 5MB limit, balance validation, and unique active claim constraint.
     */
    @Transactional
    public PaymentVerification createVerificationRequest(String groupId,
                                                         String fromUserId,
                                                         String toUserId,
                                                         BigDecimal amount,
                                                         LocalDate paymentDate,
                                                         String paymentMethod,
                                                         String transactionReference,
                                                         String notes,
                                                         MultipartFile file) throws IOException {
        return createVerificationRequest(
                groupId, fromUserId, toUserId, amount, paymentDate, paymentMethod, transactionReference, notes, file, null
        );
    }

    /**
     * Submits a payment verification claim optionally linked to a Feature 13 installment item.
     */
    @Transactional
    public PaymentVerification createVerificationRequest(String groupId,
                                                         String fromUserId,
                                                         String toUserId,
                                                         BigDecimal amount,
                                                         LocalDate paymentDate,
                                                         String paymentMethod,
                                                         String transactionReference,
                                                         String notes,
                                                         MultipartFile file,
                                                         Long installmentItemId) throws IOException {
        if (accountStatus != null) {
            accountStatus.requireCanUseFeatures(fromUserId);
        }                                                
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Payment verification requires an active database transaction.");
        }
        if (fromUserId == null || toUserId == null || fromUserId.trim().equalsIgnoreCase(toUserId.trim())) {
            throw new IllegalArgumentException("Debtor and creditor must be two different group members.");
        }
        String cleanGroupId = groupId != null ? groupId.trim() : "";
        String cleanFromUserId = fromUserId.trim();
        String cleanToUserId = toUserId.trim();

        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Payment amount must be greater than zero.");
        }
        if (paymentDate == null) {
            throw new IllegalArgumentException("Payment date is required.");
        }
        if (paymentDate.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Payment date cannot be in the future.");
        }
        if (paymentMethod == null || paymentMethod.isBlank()) {
            throw new IllegalArgumentException("Payment method is required.");
        }
        if (notes != null && notes.trim().length() > 255) {
            throw new IllegalArgumentException("Notes cannot exceed 255 characters.");
        }
        if (transactionReference != null && transactionReference.trim().length() > 255) {
            throw new IllegalArgumentException("Transaction reference cannot exceed 255 characters.");
        }

        BigDecimal claimedAmount = amount.setScale(2, RoundingMode.HALF_UP);

        // Validate debt relationship using DebtSimplificationService
        List<String> groupMembers = resolveMembersForGroup(cleanGroupId);
        DebtOverview overview = debtService.getOverview(cleanGroupId, groupMembers);
        if (overview == null && groupId != null && !groupId.equals(cleanGroupId)) {
            overview = debtService.getOverview(groupId, groupMembers);
        }
        BigDecimal owes = BigDecimal.ZERO;
        BigDecimal isOwed = BigDecimal.ZERO;
        if (overview != null && overview.getBalances() != null) {
            for (MemberBalance b : overview.getBalances()) {
                if (b.getUserId().equalsIgnoreCase(cleanFromUserId)) {
                    owes = b.isOwing() ? b.getAbsoluteBalance() : BigDecimal.ZERO;
                }
                if (b.getUserId().equalsIgnoreCase(cleanToUserId)) {
                    isOwed = b.isOwed() ? b.getAbsoluteBalance() : BigDecimal.ZERO;
                }
            }
        }

        if (owes.signum() <= 0) {
            throw new IllegalStateException(cleanFromUserId + " does not currently owe any debt in group " + cleanGroupId + ".");
        }
        if (isOwed.signum() <= 0) {
            throw new IllegalStateException(cleanToUserId + " is not currently owed any money in group " + cleanGroupId + ".");
        }
        if (claimedAmount.compareTo(owes) > 0 || claimedAmount.compareTo(isOwed) > 0) {
            throw new IllegalStateException("Claimed payment (৳" + claimedAmount + ") exceeds outstanding debt (maximum ৳"
                    + owes.min(isOwed) + ").");
        }

        String canonicalKey = buildCanonicalActiveClaimKey(cleanGroupId, cleanFromUserId, cleanToUserId);

        // Fast check considering canonical key, existing active keys, and case-insensitive member pair matches
        boolean activeExists = verificationRepository.existsByActiveClaimKey(canonicalKey)
                || verificationRepository.existsActiveClaimNormalized(
                        cleanGroupId, cleanFromUserId, cleanToUserId, List.of(VerificationStatus.PENDING, VerificationStatus.DISPUTED))
                || verificationRepository.existsByGroupIdAndFromUserIdAndToUserIdAndStatusIn(
                        cleanGroupId, fromUserId, toUserId, List.of(VerificationStatus.PENDING, VerificationStatus.DISPUTED));
        if (activeExists) {
            throw new ActiveClaimConflictException("Another payment claim is currently active between "
                    + cleanFromUserId + " and " + cleanToUserId + ". Please wait for it to be verified before submitting another.");
        }

        // Validate evidence file
        String fileType = validateAndDetectFileType(file);

        // Ensure upload directory exists
        if (!Files.exists(uploadDir)) {
            Files.createDirectories(uploadDir);
        }

        String originalName = file.getOriginalFilename() != null ? Paths.get(file.getOriginalFilename()).getFileName().toString() : "evidence";
        String extension = "";
        int dot = originalName.lastIndexOf('.');
        if (dot >= 0) {
            extension = originalName.substring(dot).toLowerCase();
        }

        String storedName = UUID.randomUUID() + extension;
        Path targetPath = uploadDir.resolve(storedName).normalize();
        if (!targetPath.startsWith(uploadDir.normalize())) {
            throw new SecurityException("Path traversal attempt detected in filename.");
        }
        String fileSha256 = sha256(file.getBytes());

        // Write file to disk
        Files.copy(file.getInputStream(), targetPath, StandardCopyOption.REPLACE_EXISTING);

        // Register Spring TransactionSynchronization callback
        registerEvidenceCleanupSynchronization(targetPath);

        // Prepare entity
        PaymentVerification pv = new PaymentVerification();
        pv.setGroupId(groupId.trim());
        pv.setFromUserId(fromUserId.trim());
        pv.setToUserId(toUserId.trim());
        pv.setAmount(claimedAmount);
        pv.setPaymentDate(paymentDate);
        pv.setPaymentMethod(paymentMethod.trim());
        pv.setTransactionReference(transactionReference != null ? transactionReference.trim() : null);
        pv.setNotes(notes != null ? notes.trim() : null);
        pv.setOriginalFileName(originalName);
        pv.setStoredFileName(storedName);
        pv.setFileType(fileType);
        pv.setStatus(VerificationStatus.PENDING);
        pv.setCreatedAt(LocalDateTime.now());
        pv.setActiveClaimKey(canonicalKey);
        pv.setInstallmentItemId(installmentItemId);
        pv.setFileSha256(fileSha256);

        PaymentVerification saved;
        try {
            saved = verificationRepository.saveAndFlush(pv);
        } catch (DataIntegrityViolationException ex) {
            if (isExactActiveClaimConstraintViolation(ex)) {
                throw new ActiveClaimConflictException(
                        "Another payment claim was just submitted or disputed for this member pair. Please review existing claims before submitting."
                );
            }
            throw ex;
        }
        // Feature 18: rules run in this transaction. A failing rule is logged and never blocks the claim.
        if (anomalyEngine != null) {
            anomalyEngine.runFor(new RuleContext(RecordType.PAYMENT_VERIFICATION, saved.getId(), cleanGroupId, LocalDateTime.now()));
        }
        return saved;
    }

    // SHA-256 of the file bytes, written as lower-case hex.
    static String sha256(byte[] bytes) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
    }

    /**
     * Receiver confirms payment receipt.
     * Atomically locks the claim, delegates to DebtSimplificationService.recordPayment,
     * updates status to CONFIRMED, and releases the active claim key.
     */
    @Transactional
    public PaymentVerification confirmPayment(Long verificationId, String receiverId) {
        PaymentVerification verification = verificationRepository.findByIdForUpdate(verificationId)
                .orElseThrow(() -> new IllegalArgumentException("Payment verification request not found."));

        if (!verification.getToUserId().equalsIgnoreCase(receiverId)) {
            throw new IllegalStateException("Only the intended receiver (" + verification.getToUserId() + ") can confirm this payment.");
        }
        if (verification.getStatus() != VerificationStatus.PENDING) {
            throw new IllegalStateException("Payment verification is not in PENDING state (Current status: " + verification.getStatus() + ").");
        }

        // Delegate to existing ledger service (acquires group advisory lock inside transaction)
        DebtSettlement settlement = debtService.recordPayment(
                verification.getGroupId(),
                verification.getFromUserId(),
                verification.getToUserId(),
                verification.getAmount(),
                receiverId
        );

        verification.setStatus(VerificationStatus.CONFIRMED);
        verification.setLinkedSettlementId(settlement.getId());
        verification.setActiveClaimKey(null); // Release active key
        verification.setVerifiedAt(LocalDateTime.now());

        PaymentVerification saved = verificationRepository.save(verification);
        notifyConfirmed(saved);
        return saved;
    }

    /**
     * Receiver rejects payment claim.
     * Atomically locks the claim, sets status to REJECTED, stores rejection reason,
     * releases the active claim key, and leaves the ledger untouched.
     */
    @Transactional
    public PaymentVerification rejectPayment(Long verificationId, String receiverId, String rejectionReason) {
        if (rejectionReason == null || rejectionReason.isBlank()) {
            throw new IllegalArgumentException("A rejection reason must be provided.");
        }
        if (rejectionReason.trim().length() > 255) {
            throw new IllegalArgumentException("Rejection reason cannot exceed 255 characters.");
        }

        PaymentVerification verification = verificationRepository.findByIdForUpdate(verificationId)
                .orElseThrow(() -> new IllegalArgumentException("Payment verification request not found."));

        if (!verification.getToUserId().equalsIgnoreCase(receiverId)) {
            throw new IllegalStateException("Only the intended receiver (" + verification.getToUserId() + ") can reject this payment.");
        }
        if (verification.getStatus() != VerificationStatus.PENDING) {
            throw new IllegalStateException("Payment verification is not in PENDING state (Current status: " + verification.getStatus() + ").");
        }

        verification.setStatus(VerificationStatus.REJECTED);
        verification.setRejectionReason(rejectionReason.trim());
        verification.setActiveClaimKey(null); // Release active key
        verification.setVerifiedAt(LocalDateTime.now());

        PaymentVerification saved = verificationRepository.save(verification);
        notifyRejected(saved);
        return saved;
    }

    /**
     * Debtor disputes a previously rejected claim.
     * Transitions from REJECTED to DISPUTED, reacquires the active claim key, and awaits admin review.
     */
    @Transactional
    public PaymentVerification disputeRejection(Long verificationId, String debtorId, String disputeReason) {
        if (disputeReason == null || disputeReason.isBlank()) {
            throw new IllegalArgumentException("A dispute reason must be provided.");
        }
        if (disputeReason.trim().length() > 255) {
            throw new IllegalArgumentException("Dispute reason cannot exceed 255 characters.");
        }

        PaymentVerification verification = verificationRepository.findByIdForUpdate(verificationId)
                .orElseThrow(() -> new IllegalArgumentException("Payment verification request not found."));

        if (!verification.getFromUserId().equalsIgnoreCase(debtorId)) {
            throw new SecurityException("Only the debtor (" + verification.getFromUserId() + ") can dispute this rejected claim.");
        }
        if (verification.getStatus() != VerificationStatus.REJECTED) {
            throw new IllegalStateException("Only claims in REJECTED status can be disputed (Current status: " + verification.getStatus() + ").");
        }

        String canonicalKey = buildCanonicalActiveClaimKey(verification.getGroupId(), verification.getFromUserId(), verification.getToUserId());

        // Fast in-memory check to ensure no active claim exists between this debtor & creditor pair
        boolean activeExists = verificationRepository.existsByActiveClaimKey(canonicalKey)
                || verificationRepository.existsActiveClaimNormalized(
                        verification.getGroupId(), verification.getFromUserId(), verification.getToUserId(),
                        List.of(VerificationStatus.PENDING, VerificationStatus.DISPUTED))
                || verificationRepository.existsByGroupIdAndFromUserIdAndToUserIdAndStatusIn(
                        verification.getGroupId(), verification.getFromUserId(), verification.getToUserId(),
                        List.of(VerificationStatus.PENDING, VerificationStatus.DISPUTED));
        if (activeExists) {
            throw new ActiveClaimConflictException("Cannot dispute this claim: A new claim was just submitted for this member pair. Please resolve the active claim first.");
        }

        verification.setActiveClaimKey(canonicalKey);
        verification.setStatus(VerificationStatus.DISPUTED);
        verification.setDisputeReason(disputeReason.trim());

        try {
            PaymentVerification saved = verificationRepository.saveAndFlush(verification);
            notifyDisputed(saved);
            return saved;
        } catch (DataIntegrityViolationException ex) {
            if (isExactActiveClaimConstraintViolation(ex)) {
                throw new ActiveClaimConflictException(
                        "Cannot dispute this claim: A new claim was just submitted for this member pair. Please resolve the active claim first."
                );
            }
            throw ex;
        }
    }

    /**
     * Administrator reviews a DISPUTED claim.
     * Strictly restricted to claims in DISPUTED status.
     * If CONFIRM: delegates to debtService.recordPayment, sets RESOLVED_CONFIRMED.
     * If REJECT: sets RESOLVED_REJECTED (ledger untouched).
     */
    @Transactional
    public PaymentVerification adminResolve(Long verificationId, String adminId, String decision, String adminNote) {
        if (decision == null || (!decision.equalsIgnoreCase("CONFIRM") && !decision.equalsIgnoreCase("REJECT"))) {
            throw new IllegalArgumentException("Admin decision must be either CONFIRM or REJECT.");
        }
        if (adminNote == null || adminNote.isBlank()) {
            throw new IllegalArgumentException("An administrator review note is required.");
        }
        if (adminNote.trim().length() > 255) {
            throw new IllegalArgumentException("Administrator note cannot exceed 255 characters.");
        }

        Optional<PaymentVerification> verificationOpt = verificationRepository.findByIdForUpdate(verificationId);
        if (verificationOpt.isEmpty()) {
            // Check admin role first so unauthorized callers cannot probe whether an ID exists.
            authService.checkAdmin(adminId);
            throw new IllegalArgumentException("Payment verification request not found.");
        }
        PaymentVerification verification = verificationOpt.get();

        if (verification.getGroupId() != null && verification.getGroupId().startsWith("grp_")) {
            if (!isAuthorizedGroupAdmin(verification.getGroupId(), adminId)) {
                throw new SecurityException("Access denied: User '" + adminId + "' is not an authorized administrator for group " + verification.getGroupId() + ".");
            }
        } else {
            authService.checkAdmin(adminId);
        }

        if (verification.getStatus() != VerificationStatus.DISPUTED) {
            throw new IllegalStateException("Administrator review is restricted strictly to claims in DISPUTED status (Current status: "
                    + verification.getStatus() + ").");
        }

        if (decision.equalsIgnoreCase("CONFIRM")) {
            DebtSettlement settlement = debtService.recordPayment(
                    verification.getGroupId(),
                    verification.getFromUserId(),
                    verification.getToUserId(),
                    verification.getAmount(),
                    adminId
            );
            verification.setStatus(VerificationStatus.RESOLVED_CONFIRMED);
            verification.setLinkedSettlementId(settlement.getId());
        } else {
            verification.setStatus(VerificationStatus.RESOLVED_REJECTED);
        }

        verification.setActiveClaimKey(null); // Release active key
        verification.setReviewedByAdminId(adminId);
        verification.setAdminNote(adminNote.trim());
        verification.setResolvedAt(LocalDateTime.now());

        PaymentVerification saved = verificationRepository.save(verification);
        if (saved.getStatus() == VerificationStatus.RESOLVED_CONFIRMED) {
            notifyConfirmed(saved);
        } else {
            notifyRejected(saved);
        }
        return saved;
    }

    private void notifyConfirmed(PaymentVerification verification) {
        if (directListener != null) {
            directListener.onVerificationConfirmed(verification);
        }
        if (listenerProvider != null) {
            listenerProvider.orderedStream().forEach(l -> l.onVerificationConfirmed(verification));
        }
    }

    private void notifyRejected(PaymentVerification verification) {
        if (directListener != null) {
            directListener.onVerificationRejected(verification);
        }
        if (listenerProvider != null) {
            listenerProvider.orderedStream().forEach(l -> l.onVerificationRejected(verification));
        }
    }

    private void notifyDisputed(PaymentVerification verification) {
        if (directListener != null) {
            directListener.onVerificationDisputed(verification);
        }
        if (listenerProvider != null) {
            listenerProvider.orderedStream().forEach(l -> l.onVerificationDisputed(verification));
        }
    }

    /**
     * Builds a canonical active claim key by trimming and lowercasing group and member identifiers.
     * Prevents case-sensitivity or whitespace bypasses of the unique active claim constraint.
     */
    public static String buildCanonicalActiveClaimKey(String groupId, String fromUserId, String toUserId) {
        if (groupId == null || fromUserId == null || toUserId == null) {
            return null;
        }
        return groupId.trim().toLowerCase(Locale.ROOT) + ":" + fromUserId.trim().toLowerCase(Locale.ROOT) + ":" + toUserId.trim().toLowerCase(Locale.ROOT);
    }

    // --- Query Operations ---

    public PaymentVerification getVerificationById(Long id) {
        return verificationRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Payment verification request not found: #" + id));
    }

    public List<PaymentVerification> getPendingVerificationsForReceiver(String groupId, String receiverId) {
        if (groupId == null || groupId.isBlank() || receiverId == null || receiverId.isBlank()) {
            return List.of();
        }
        return verificationRepository.findByGroupIdAndToUserIdIgnoreCaseAndStatusOrderByCreatedAtDesc(
                groupId.trim(), receiverId.trim(), VerificationStatus.PENDING);
    }

    public List<PaymentVerification> getClaimsByDebtor(String groupId, String debtorId) {
        if (groupId == null || groupId.isBlank() || debtorId == null || debtorId.isBlank()) {
            return List.of();
        }
        return verificationRepository.findByGroupIdAndFromUserIdIgnoreCaseOrderByCreatedAtDesc(
                groupId.trim(), debtorId.trim());
    }

    public List<PaymentVerification> getAllVerificationsForGroup(String groupId) {
        return verificationRepository.findByGroupIdOrderByCreatedAtDesc(groupId);
    }

    public List<PaymentVerification> getDisputedVerifications(String groupId) {
        return verificationRepository.findByGroupIdAndStatus(groupId, VerificationStatus.DISPUTED);
    }

    /**
     * Loads evidence resource safely, ensuring requester is debtor, creditor, or administrator.
     */
    public Resource loadEvidenceResource(Long verificationId, String requestingUserId) throws IOException {
        PaymentVerification pv = getVerificationById(verificationId);
        if (pv.getGroupId() != null && pv.getGroupId().startsWith("grp_")) {
            if (requestingUserId == null || requestingUserId.isBlank()) {
                throw new SecurityException("Access denied: Anonymous users cannot access payment evidence.");
            }
            String user = requestingUserId.trim();
            boolean isDebtor = user.equalsIgnoreCase(pv.getFromUserId());
            boolean isCreditor = user.equalsIgnoreCase(pv.getToUserId());
            boolean isGroupOwner = isAuthorizedGroupAdmin(pv.getGroupId(), user);
            if (!isDebtor && !isCreditor && !isGroupOwner) {
                throw new SecurityException("Access denied: You are not authorized to view this payment evidence.");
            }
        } else {
            authService.checkEvidenceAccess(pv, requestingUserId);
        }

        Path target = uploadDir.resolve(pv.getStoredFileName()).normalize();
        if (!target.startsWith(uploadDir.normalize())) {
            throw new SecurityException("Path traversal attempt detected.");
        }
        if (!Files.exists(target)) {
            throw new FileNotFoundException("Evidence file not found on server.");
        }

        try {
            Resource resource = new UrlResource(target.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            } else {
                throw new FileNotFoundException("Evidence file is not readable.");
            }
        } catch (MalformedURLException e) {
            throw new FileNotFoundException("Evidence file URL is malformed: " + e.getMessage());
        }
    }

    // --- Helper Validation & Lifecycle Methods ---

    /**
     * Validates file size, extension, and binary magic bytes. Returns "IMAGE" or "PDF".
     */
    private String validateAndDetectFileType(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Please select an evidence screenshot or PDF receipt to upload.");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Evidence file exceeds maximum permitted size of 5MB.");
        }

        String originalName = file.getOriginalFilename();
        if (originalName == null || !originalName.contains(".")) {
            throw new IllegalArgumentException("Evidence file must have a valid extension (.jpg, .jpeg, .png, .webp, .pdf).");
        }

        String extension = originalName.substring(originalName.lastIndexOf('.')).toLowerCase();
        Set<String> allowedExtensions = Set.of(".jpg", ".jpeg", ".png", ".webp", ".pdf");
        if (!allowedExtensions.contains(extension)) {
            throw new IllegalArgumentException("Unsupported file extension '" + extension + "'. Allowed extensions: .jpg, .jpeg, .png, .webp, .pdf.");
        }

        // Validate Magic Bytes (File Signatures)
        try (InputStream is = file.getInputStream()) {
            byte[] header = new byte[12];
            int read = is.read(header, 0, header.length);
            if (read < 4) {
                throw new IllegalArgumentException("Uploaded file is truncated or empty.");
            }

            boolean isJpeg = (header[0] == (byte) 0xFF && header[1] == (byte) 0xD8 && header[2] == (byte) 0xFF);
            boolean isPng = (read >= 8 && header[0] == (byte) 0x89 && header[1] == (byte) 0x50 && header[2] == (byte) 0x4E
                    && header[3] == (byte) 0x47 && header[4] == (byte) 0x0D && header[5] == (byte) 0x0A
                    && header[6] == (byte) 0x1A && header[7] == (byte) 0x0A);
            boolean isPdf = (header[0] == (byte) 0x25 && header[1] == (byte) 0x50 && header[2] == (byte) 0x44 && header[3] == (byte) 0x46); // %PDF
            boolean isWebp = (read >= 12 && header[0] == (byte) 'R' && header[1] == (byte) 'I' && header[2] == (byte) 'F' && header[3] == (byte) 'F'
                    && header[8] == (byte) 'W' && header[9] == (byte) 'E' && header[10] == (byte) 'B' && header[11] == (byte) 'P');

            if (extension.equals(".pdf")) {
                if (!isPdf) throw new IllegalArgumentException("File content signature does not match PDF format.");
                return "PDF";
            } else if (extension.equals(".png")) {
                if (!isPng) throw new IllegalArgumentException("File content signature does not match PNG format.");
                return "IMAGE";
            } else if (extension.equals(".jpg") || extension.equals(".jpeg")) {
                if (!isJpeg) throw new IllegalArgumentException("File content signature does not match JPEG format.");
                return "IMAGE";
            } else if (extension.equals(".webp")) {
                if (!isWebp) throw new IllegalArgumentException("File content signature does not match WEBP format.");
                return "IMAGE";
            }
        }
        throw new IllegalArgumentException("Unable to determine valid file signature.");
    }

    /**
     * Registers Spring TransactionSynchronization to clean up the evidence file if the transaction fails.
     * Preserves file on STATUS_COMMITTED and STATUS_UNKNOWN; deletes file on STATUS_ROLLED_BACK.
     */
    private void registerEvidenceCleanupSynchronization(Path targetPath) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    switch (status) {
                        case TransactionSynchronization.STATUS_COMMITTED -> {
                            log.debug("Transaction committed. Preserving evidence file: {}", targetPath);
                        }
                        case TransactionSynchronization.STATUS_ROLLED_BACK -> {
                            try {
                                boolean deleted = Files.deleteIfExists(targetPath);
                                if (deleted) {
                                    log.info("Cleaned up evidence file after transaction rollback: {}", targetPath);
                                }
                            } catch (IOException | SecurityException ex) {
                                log.error("[EVIDENCE_CLEANUP_FAILED] Failed to delete orphaned evidence file after confirmed rollback. File: {}, Reason: {}. Manual audit required.",
                                        targetPath.toAbsolutePath(), ex.getMessage(), ex);
                            }
                        }
                        case TransactionSynchronization.STATUS_UNKNOWN -> {
                            log.warn("[EVIDENCE_TRANSACTION_UNCERTAIN] Transaction completed with STATUS_UNKNOWN. Evidence file preserved on disk to prevent missing evidence: {}. Manual reconciliation required.",
                                    targetPath.toAbsolutePath());
                        }
                        default -> {
                            log.warn("Transaction completed with unrecognized status [{}]. Preserving evidence: {}",
                                    status, targetPath.toAbsolutePath());
                        }
                    }
                }
            });
        }
    }

    /**
     * Structurally checks if a DataIntegrityViolationException is caused by the uk_active_payment_verification constraint.
     */
    public boolean isExactActiveClaimConstraintViolation(DataIntegrityViolationException ex) {
        Throwable current = ex;
        while (current != null) {
            // 1. Inspect Hibernate's ConstraintViolationException
            if (current instanceof org.hibernate.exception.ConstraintViolationException cve) {
                String constraint = cve.getConstraintName();
                String sqlState = cve.getSQLState();
                if ("23505".equals(sqlState) && constraint != null
                        && constraint.equalsIgnoreCase(PaymentVerification.ACTIVE_CLAIM_CONSTRAINT)) {
                    return true;
                }
            }
            // 2. Inspect standard java.sql.SQLException
            if (current instanceof java.sql.SQLException sqlEx) {
                if ("23505".equals(sqlEx.getSQLState())) {
                    String msg = sqlEx.getMessage();
                    if (msg != null && msg.toLowerCase().contains(PaymentVerification.ACTIVE_CLAIM_CONSTRAINT.toLowerCase())) {
                        return true;
                    }
                }
            }
            // 3. Inspect PostgreSQL native PSQLException reflectively if present at runtime
            if (current.getClass().getName().equals("org.postgresql.util.PSQLException")) {
                try {
                    String sqlState = (String) current.getClass().getMethod("getSQLState").invoke(current);
                    if ("23505".equals(sqlState)) {
                        Object serverError = current.getClass().getMethod("getServerErrorMessage").invoke(current);
                        if (serverError != null) {
                            String constraint = (String) serverError.getClass().getMethod("getConstraint").invoke(serverError);
                            if (constraint != null && constraint.equalsIgnoreCase(PaymentVerification.ACTIVE_CLAIM_CONSTRAINT)) {
                                return true;
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            current = current.getCause();
        }
        return false;
    }
}
