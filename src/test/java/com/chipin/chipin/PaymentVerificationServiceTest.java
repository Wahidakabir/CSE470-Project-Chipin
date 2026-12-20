package com.chipin.chipin;

import com.chipin.chipin.dto.DebtOverview;
import com.chipin.chipin.dto.MemberBalance;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.DebtSettlement;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.VerificationStatus;
import com.chipin.chipin.repository.PaymentVerificationRepository;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.PaymentVerificationService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class PaymentVerificationServiceTest {

    private PaymentVerificationRepository verificationRepository;
    private DebtSimplificationService debtService;
    private VerificationAuthorizationService authService;
    private PaymentVerificationService service;

    private static final String GROUP = "group_01";
    private static final byte[] VALID_PNG_BYTES = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x00};
    private static final byte[] VALID_JPG_BYTES = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10, 0x4A, 0x46, 0x49, 0x46, 0x00, 0x01};
    private static final byte[] VALID_PDF_BYTES = new byte[]{0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34};

    @BeforeEach
    void setUp() {
        verificationRepository = mock(PaymentVerificationRepository.class);
        debtService = mock(DebtSimplificationService.class);
        authService = mock(VerificationAuthorizationService.class);

        service = new PaymentVerificationService(verificationRepository, debtService, authService);

        // Enable simulated transaction for unit test
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        // Default mock debt setup: Afifa owes Mufliha ৳500
        MemberBalance afifaBalance = new MemberBalance("Afifa", new BigDecimal("-500.00"));
        MemberBalance muflihaBalance = new MemberBalance("Mufliha", new BigDecimal("500.00"));
        DebtOverview overview = new DebtOverview(
                List.of(afifaBalance, muflihaBalance),
                Collections.emptyList(),
                Collections.emptyList(),
                Collections.emptyList(),
                1, 0
        );
        when(debtService.getOverview(eq(GROUP), anyList())).thenReturn(overview);

        when(verificationRepository.saveAndFlush(any(PaymentVerification.class))).thenAnswer(inv -> {
            PaymentVerification pv = inv.getArgument(0);
            if (pv.getId() == null) pv.setId(101L);
            return pv;
        });
        when(verificationRepository.save(any(PaymentVerification.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clear();
        }
    }

    @Test
    void createVerification_validImage_success() throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        PaymentVerification pv = service.createVerificationRequest(
                GROUP, "Afifa", "Mufliha", new BigDecimal("200.00"),
                LocalDate.now(), "bKash", "TRX-12345", "Lunch share", file
        );

        assertNotNull(pv);
        assertEquals(VerificationStatus.PENDING, pv.getStatus());
        assertEquals("Afifa", pv.getFromUserId());
        assertEquals("Mufliha", pv.getToUserId());
        assertEquals(new BigDecimal("200.00"), pv.getAmount());
        assertEquals("IMAGE", pv.getFileType());
        assertEquals("group_01:afifa:mufliha", pv.getActiveClaimKey());
        verify(verificationRepository).saveAndFlush(any(PaymentVerification.class));
    }

    @Test
    void createVerification_validPdf_success() throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", "statement.pdf", "application/pdf", VALID_PDF_BYTES);

        PaymentVerification pv = service.createVerificationRequest(
                GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                LocalDate.now(), "Bank Transfer", "REF-999", "Notes", file
        );

        assertEquals("PDF", pv.getFileType());
        assertEquals(VerificationStatus.PENDING, pv.getStatus());
    }

    @Test
    void createVerification_unsupportedExtension_rejected() {
        MockMultipartFile file = new MockMultipartFile("file", "script.exe", "application/octet-stream", new byte[]{0x4D, 0x5A, 0x00, 0x00});

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                    LocalDate.now(), "Cash", null, null, file
            );
        });
        assertTrue(ex.getMessage().contains("Unsupported file extension"));
    }

    @Test
    void createVerification_spoofedMimeType_signatureMismatch_rejected() {
        // Disguised file: named .png but contains plain text ASCII
        MockMultipartFile file = new MockMultipartFile("file", "fake.png", "image/png", "NOT_A_PNG_HEADER".getBytes());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                    LocalDate.now(), "bKash", null, null, file
            );
        });
        assertTrue(ex.getMessage().contains("File content signature does not match PNG format"));
    }

    @Test
    void createVerification_oversizedFile_rejected() {
        byte[] largeBytes = new byte[6 * 1024 * 1024]; // 6 MB
        System.arraycopy(VALID_PNG_BYTES, 0, largeBytes, 0, VALID_PNG_BYTES.length);
        MockMultipartFile file = new MockMultipartFile("file", "huge.png", "image/png", largeBytes);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                    LocalDate.now(), "bKash", null, null, file
            );
        });
        assertTrue(ex.getMessage().contains("exceeds maximum permitted size of 5MB"));
    }

    @Test
    void createVerification_debtorDoesNotOwe_rejected() {
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        // Sayma has 0 balance (owes nothing)
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Sayma", "Mufliha", new BigDecimal("50.00"),
                    LocalDate.now(), "Cash", null, null, file
            );
        });
        assertTrue(ex.getMessage().contains("does not currently owe any debt"));
    }

    @Test
    void createVerification_amountExceedsDebt_rejected() {
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        // Afifa owes 500, but claims paying 600
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("600.00"),
                    LocalDate.now(), "Cash", null, null, file
            );
        });
        assertTrue(ex.getMessage().contains("exceeds outstanding debt"));
    }

    @Test
    void createVerification_duplicateActiveClaim_rejected() {
        when(verificationRepository.existsByGroupIdAndFromUserIdAndToUserIdAndStatusIn(
                eq(GROUP), eq("Afifa"), eq("Mufliha"), anyCollection())).thenReturn(true);

        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        assertThrows(ActiveClaimConflictException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                    LocalDate.now(), "bKash", null, null, file
            );
        });
    }

    @Test
    void confirmPayment_validReceiver_ledgerUpdated() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(1L);
        pv.setGroupId(GROUP);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setAmount(new BigDecimal("200.00"));
        pv.setStatus(VerificationStatus.PENDING);
        pv.setActiveClaimKey("group_01:Afifa:Mufliha");

        when(verificationRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pv));

        DebtSettlement settlement = new DebtSettlement();
        settlement.setId(88L);
        when(debtService.recordPayment(eq(GROUP), eq("Afifa"), eq("Mufliha"), eq(new BigDecimal("200.00")), eq("Mufliha")))
                .thenReturn(settlement);

        PaymentVerification result = service.confirmPayment(1L, "Mufliha");

        assertEquals(VerificationStatus.CONFIRMED, result.getStatus());
        assertEquals(88L, result.getLinkedSettlementId());
        assertNull(result.getActiveClaimKey(), "Active key must be cleared on confirmation");
        assertNotNull(result.getVerifiedAt());
        verify(debtService).recordPayment(eq(GROUP), eq("Afifa"), eq("Mufliha"), eq(new BigDecimal("200.00")), eq("Mufliha"));
    }

    @Test
    void confirmPayment_wrongReceiver_rejected() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(1L);
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.PENDING);

        when(verificationRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pv));

        // Musarrat is not the receiver
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            service.confirmPayment(1L, "Musarrat");
        });
        assertTrue(ex.getMessage().contains("Only the intended receiver"));
    }

    @Test
    void confirmPayment_debtorSelfApproval_rejected() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(1L);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.PENDING);

        when(verificationRepository.findByIdForUpdate(1L)).thenReturn(Optional.of(pv));

        // Debtor Afifa tries to confirm her own claim
        assertThrows(IllegalStateException.class, () -> {
            service.confirmPayment(1L, "Afifa");
        });
    }

    @Test
    void rejectPayment_validReceiver_reasonSaved_ledgerUnchanged() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(2L);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.PENDING);
        pv.setActiveClaimKey("group_01:Afifa:Mufliha");

        when(verificationRepository.findByIdForUpdate(2L)).thenReturn(Optional.of(pv));

        PaymentVerification result = service.rejectPayment(2L, "Mufliha", "No bKash SMS received");

        assertEquals(VerificationStatus.REJECTED, result.getStatus());
        assertEquals("No bKash SMS received", result.getRejectionReason());
        assertNull(result.getActiveClaimKey(), "Active key must be cleared on rejection");
        verify(debtService, never()).recordPayment(any(), any(), any(), any(), any());
    }

    @Test
    void disputeRejection_validDebtor_disputedStatus() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(3L);
        pv.setGroupId(GROUP);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.REJECTED);

        when(verificationRepository.findByIdForUpdate(3L)).thenReturn(Optional.of(pv));
        when(verificationRepository.existsByActiveClaimKey(any())).thenReturn(false);
        when(verificationRepository.existsActiveClaimNormalized(any(), any(), any(), anyCollection()))
                .thenReturn(false);

        PaymentVerification result = service.disputeRejection(3L, "Afifa", "TrxID matches SMS statement");

        assertEquals(VerificationStatus.DISPUTED, result.getStatus());
        assertEquals("TrxID matches SMS statement", result.getDisputeReason());
        assertEquals("group_01:afifa:mufliha", result.getActiveClaimKey(), "Must reacquire active key upon dispute");
    }

    @Test
    void adminResolve_confirm_ledgerUpdated() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(4L);
        pv.setGroupId(GROUP);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setAmount(new BigDecimal("300.00"));
        pv.setStatus(VerificationStatus.DISPUTED);
        pv.setActiveClaimKey("group_01:afifa:mufliha");

        when(verificationRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(pv));

        DebtSettlement settlement = new DebtSettlement();
        settlement.setId(99L);
        when(debtService.recordPayment(eq(GROUP), eq("Afifa"), eq("Mufliha"), eq(new BigDecimal("300.00")), eq("Afifa")))
                .thenReturn(settlement);

        PaymentVerification result = service.adminResolve(4L, "Afifa", "CONFIRM", "Verified via bank ledger");

        assertEquals(VerificationStatus.RESOLVED_CONFIRMED, result.getStatus());
        assertEquals(99L, result.getLinkedSettlementId());
        assertEquals("Afifa", result.getReviewedByAdminId());
        assertEquals("Verified via bank ledger", result.getAdminNote());
        assertNull(result.getActiveClaimKey());
        verify(debtService).recordPayment(eq(GROUP), eq("Afifa"), eq("Mufliha"), eq(new BigDecimal("300.00")), eq("Afifa"));
    }

    @Test
    void adminResolve_upholdReject_ledgerUnchanged() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(5L);
        pv.setGroupId(GROUP);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.DISPUTED);
        pv.setActiveClaimKey("group_01:afifa:mufliha");

        when(verificationRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(pv));

        PaymentVerification result = service.adminResolve(5L, "Afifa", "REJECT", "Screenshot was edited");

        assertEquals(VerificationStatus.RESOLVED_REJECTED, result.getStatus());
        assertNull(result.getActiveClaimKey());
        verify(debtService, never()).recordPayment(any(), any(), any(), any(), any());
    }

    @Test
    void adminResolve_nonAdmin_securityException() {
        doThrow(new SecurityException("Access denied")).when(authService).checkAdmin("Musarrat");

        assertThrows(SecurityException.class, () -> {
            service.adminResolve(5L, "Musarrat", "CONFIRM", "Note");
        });
    }

    @Test
    void evidenceAccess_unauthorizedUser_securityException() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(6L);
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");

        when(verificationRepository.findById(6L)).thenReturn(Optional.of(pv));
        doThrow(new SecurityException("Access denied")).when(authService).checkEvidenceAccess(pv, "Sayma");

        assertThrows(SecurityException.class, () -> {
            service.loadEvidenceResource(6L, "Sayma");
        });
    }

    // --- Focused Unit Tests: Correction A (Text Length Validation) ---

    @Test
    void createVerificationRequest_textLengthValidation_rejectsOversizedFields() {
        String longText = "A".repeat(256);
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        // Notes exceeding 255 chars
        IllegalArgumentException ex1 = assertThrows(IllegalArgumentException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                    LocalDate.now(), "bKash", "TRX-1", longText, file
            );
        });
        assertTrue(ex1.getMessage().contains("Notes cannot exceed 255 characters"));

        // Transaction reference exceeding 255 chars
        IllegalArgumentException ex2 = assertThrows(IllegalArgumentException.class, () -> {
            service.createVerificationRequest(
                    GROUP, "Afifa", "Mufliha", new BigDecimal("100.00"),
                    LocalDate.now(), "bKash", longText, "Valid notes", file
            );
        });
        assertTrue(ex2.getMessage().contains("Transaction reference cannot exceed 255 characters"));
    }

    @Test
    void rejectPayment_textLengthValidation_rejectsOversizedReason() {
        String longReason = "R".repeat(256);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            service.rejectPayment(1L, "Mufliha", longReason);
        });
        assertTrue(ex.getMessage().contains("Rejection reason cannot exceed 255 characters"));
    }

    @Test
    void disputeRejection_textLengthValidation_rejectsOversizedReason() {
        String longReason = "D".repeat(256);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            service.disputeRejection(1L, "Afifa", longReason);
        });
        assertTrue(ex.getMessage().contains("Dispute reason cannot exceed 255 characters"));
    }

    @Test
    void adminResolve_textLengthValidation_rejectsOversizedNote() {
        String longNote = "N".repeat(256);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            service.adminResolve(1L, "Afifa", "CONFIRM", longNote);
        });
        assertTrue(ex.getMessage().contains("Administrator note cannot exceed 255 characters"));
    }

    // --- Focused Unit Tests: Correction B (Canonical Active Claim Keys) ---

    @Test
    void createVerificationRequest_canonicalActiveClaimKey_normalizesCapitalizationAndWhitespace() throws IOException {
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        // Input with mixed casing and leading/trailing whitespace
        PaymentVerification pv = service.createVerificationRequest(
                "  group_01  ", "  AFIFA  ", "  mufLiHa  ", new BigDecimal("150.00"),
                LocalDate.now(), "bKash", "TRX-99", "Lunch", file
        );

        assertNotNull(pv);
        // Displayed usernames are trimmed but original casing is preserved
        assertEquals("AFIFA", pv.getFromUserId());
        assertEquals("mufLiHa", pv.getToUserId());
        assertEquals("group_01", pv.getGroupId());
        // Active claim key is strictly lowercased, trimmed, and canonicalized
        assertEquals("group_01:afifa:mufliha", pv.getActiveClaimKey());
    }

    @Test
    void createVerificationRequest_duplicateCanonicalClaim_withDifferentCasingAndWhitespace_rejected() {
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", VALID_PNG_BYTES);

        // Simulate that an active claim already exists under canonical key
        when(verificationRepository.existsByActiveClaimKey("group_01:afifa:mufliha")).thenReturn(true);

        // Submitting with different capitalization and whitespace should detect the conflict
        ActiveClaimConflictException conflict = assertThrows(ActiveClaimConflictException.class, () -> {
            service.createVerificationRequest(
                    "group_01", "  afifa  ", "  MUFLIHA  ", new BigDecimal("100.00"),
                    LocalDate.now(), "bKash", "TRX-2", "Notes", file
            );
        });

        assertTrue(conflict.getMessage().contains("Another payment claim is currently active"));
    }

    @Test
    void disputeRejection_duplicateCanonicalClaim_withDifferentCasing_rejected() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(8L);
        pv.setGroupId("group_01");
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.REJECTED);

        when(verificationRepository.findByIdForUpdate(8L)).thenReturn(Optional.of(pv));
        // Simulate that a newer claim has already acquired the canonical key under different casing
        when(verificationRepository.existsByActiveClaimKey("group_01:afifa:mufliha")).thenReturn(true);

        ActiveClaimConflictException conflict = assertThrows(ActiveClaimConflictException.class, () -> {
            service.disputeRejection(8L, "Afifa", "Disputing older claim");
        });

        assertTrue(conflict.getMessage().contains("Cannot dispute this claim"));
    }

    @Test
    void claimRetrievalQueries_caseInsensitiveAndTrimmed_delegatesToNormalizedQueries() {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(55L);
        pv.setGroupId("group_01");
        pv.setFromUserId("Afifa");
        pv.setToUserId("Mufliha");
        pv.setStatus(VerificationStatus.PENDING);

        when(verificationRepository.findByGroupIdAndFromUserIdIgnoreCaseOrderByCreatedAtDesc("group_01", "Afifa"))
                .thenReturn(List.of(pv));
        when(verificationRepository.findByGroupIdAndToUserIdIgnoreCaseAndStatusOrderByCreatedAtDesc(
                "group_01", "Mufliha", VerificationStatus.PENDING))
                .thenReturn(List.of(pv));

        List<PaymentVerification> debtorClaims = service.getClaimsByDebtor("  group_01  ", "  Afifa  ");
        List<PaymentVerification> receiverPending = service.getPendingVerificationsForReceiver("  group_01  ", "  Mufliha  ");

        assertEquals(1, debtorClaims.size());
        assertEquals(55L, debtorClaims.get(0).getId());
        assertEquals(1, receiverPending.size());
        assertEquals(55L, receiverPending.get(0).getId());
    }

    @Test
    void verificationAuthorizationService_isAdmin_isCaseInsensitiveAndTrimmed() {
        VerificationAuthorizationService realAuth = new VerificationAuthorizationService("Afifa, Test User");

        assertTrue(realAuth.isAdmin("Afifa"));
        assertTrue(realAuth.isAdmin("afifa"));
        assertTrue(realAuth.isAdmin("  AFIFA  "));
        assertTrue(realAuth.isAdmin("test user"));
        assertFalse(realAuth.isAdmin("Mufliha"));
    }
}
