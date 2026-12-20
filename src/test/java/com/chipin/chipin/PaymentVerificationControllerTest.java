package com.chipin.chipin;

import com.chipin.chipin.controller.CurrentUserAdvice;
import com.chipin.chipin.controller.PaymentVerificationController;
import com.chipin.chipin.dto.DebtOverview;
import com.chipin.chipin.dto.PaymentVerificationResponseDTO;
import com.chipin.chipin.exception.ActiveClaimConflictException;
import com.chipin.chipin.model.PaymentVerification;
import com.chipin.chipin.model.VerificationStatus;
import com.chipin.chipin.service.DebtSimplificationService;
import com.chipin.chipin.service.PaymentVerificationService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.view.InternalResourceViewResolver;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PaymentVerificationControllerTest {

    private PaymentVerificationService verificationService;
    private DebtSimplificationService debtService;
    private VerificationAuthorizationService authService;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        verificationService = mock(PaymentVerificationService.class);
        debtService = mock(DebtSimplificationService.class);
        authService = new VerificationAuthorizationService("Afifa");

        when(debtService.getOverview(anyString(), anyList())).thenReturn(
                new DebtOverview(Collections.emptyList(), Collections.emptyList(),
                        Collections.emptyList(), Collections.emptyList(), 0, 0)
        );
        when(verificationService.getPendingVerificationsForReceiver(anyString(), anyString())).thenReturn(List.of());
        when(verificationService.getClaimsByDebtor(anyString(), anyString())).thenReturn(List.of());
        when(verificationService.getDisputedVerifications(anyString())).thenReturn(List.of());
        when(verificationService.getAllVerificationsForGroup(anyString())).thenReturn(List.of());

        PaymentVerificationController controller = new PaymentVerificationController(
                verificationService, debtService, authService, new CurrentUserAdvice()
        );

        InternalResourceViewResolver viewResolver = new InternalResourceViewResolver("/templates/", ".html");
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setViewResolvers(viewResolver)
                .build();
    }

    private MockHttpSession sessionFor(String username, String displayName) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(CurrentUserAdvice.SESSION_USERNAME, username);
        session.setAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME, displayName);
        return session;
    }

    private PaymentVerification sampleClaim(Long id, String from, String to, VerificationStatus status) {
        PaymentVerification pv = new PaymentVerification();
        pv.setId(id);
        pv.setGroupId("group_01");
        pv.setFromUserId(from);
        pv.setToUserId(to);
        pv.setAmount(new BigDecimal("250.00"));
        pv.setPaymentDate(LocalDate.of(2026, 6, 10));
        pv.setPaymentMethod("bKash");
        pv.setTransactionReference("TXN-100");
        pv.setOriginalFileName("receipt.png");
        pv.setStoredFileName("uuid.png");
        pv.setFileType("IMAGE");
        pv.setStatus(status);
        pv.setCreatedAt(LocalDateTime.of(2026, 6, 10, 14, 0));
        return pv;
    }

    @Test
    void getVerifications_loggedInAsAfifa_withoutCurrentUserParam_doesNotDefaultToMufliha() throws Exception {
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");

        mvc.perform(get("/verifications").session(afifaSession))
                .andExpect(status().isOk())
                .andExpect(view().name("verifications"))
                .andExpect(model().attribute("currentUser", "Afifa"))
                .andExpect(model().attribute("prefillFrom", "Afifa"))
                .andExpect(model().attribute("isAdmin", true));

        verify(verificationService).getPendingVerificationsForReceiver("group_01", "Afifa");
        verify(verificationService).getClaimsByDebtor("group_01", "Afifa");
        verify(verificationService, never()).getClaimsByDebtor(anyString(), eq("Mufliha"));
    }

    @Test
    void getVerifications_spoofedCurrentUserParam_cannotImpersonateAnotherUser() throws Exception {
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");

        mvc.perform(get("/verifications")
                        .param("currentUser", "Mufliha")
                        .param("prefillFrom", "Mufliha")
                        .session(afifaSession))
                .andExpect(status().isOk())
                .andExpect(model().attribute("currentUser", "Afifa"))
                .andExpect(model().attribute("prefillFrom", "Afifa"))
                .andExpect(model().attribute("isAdmin", true));

        verify(verificationService).getPendingVerificationsForReceiver("group_01", "Afifa");
        verify(verificationService, never()).getPendingVerificationsForReceiver(anyString(), eq("Mufliha"));
    }

    @Test
    void getVerifications_unauthenticated_redirectsToLogin() throws Exception {
        mvc.perform(get("/verifications"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void submitClaim_loggedInUserTryingToImpersonateAnotherDebtor_isBlocked() throws Exception {
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", new byte[]{1, 2, 3});

        mvc.perform(multipart("/verifications/submit")
                        .file(file)
                        .param("currentUser", "Afifa")
                        .param("fromUserId", "Mufliha")
                        .param("toUserId", "Sayma")
                        .param("amount", "200.00")
                        .param("paymentDate", "2026-06-10")
                        .param("paymentMethod", "bKash")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attribute("errorMessage", containsString("Access denied")));

        verifyNoInteractions(verificationService);
    }

    @Test
    void submitClaim_validSessionUser_savesUnderAuthenticatedUserAndPreservesSuccessFlash() throws Exception {
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", new byte[]{1, 2, 3});

        PaymentVerification saved = sampleClaim(42L, "Afifa", "Mufliha", VerificationStatus.PENDING);
        when(verificationService.createVerificationRequest(
                eq("group_01"), eq("Afifa"), eq("Mufliha"), any(), any(), eq("bKash"), any(), any(), any()))
                .thenReturn(saved);

        mvc.perform(multipart("/verifications/submit")
                        .file(file)
                        .param("fromUserId", "Afifa")
                        .param("toUserId", "Mufliha")
                        .param("amount", "250.00")
                        .param("paymentDate", "2026-06-10")
                        .param("paymentMethod", "bKash")
                        .param("transactionReference", "TXN-100")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attribute("successMessage", containsString("Payment claim submitted successfully")));

        verify(verificationService).createVerificationRequest(
                eq("group_01"), eq("Afifa"), eq("Mufliha"), eq(new BigDecimal("250.00")),
                eq(LocalDate.of(2026, 6, 10)), eq("bKash"), eq("TXN-100"), isNull(), any());
    }

    @Test
    void getVerifications_displaysSubmittedClaimForDebtorAndCreditorRegardlessOfSessionCase() throws Exception {
        PaymentVerification claim = sampleClaim(42L, "Afifa", "Mufliha", VerificationStatus.PENDING);
        when(verificationService.getClaimsByDebtor("group_01", "afifa")).thenReturn(List.of(claim));
        when(verificationService.getPendingVerificationsForReceiver("group_01", "mufliha")).thenReturn(List.of(claim));

        MvcResult debtorResult = mvc.perform(get("/verifications").session(sessionFor("afifa", "afifa")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("myClaims", hasSize(1)))
                .andReturn();

        @SuppressWarnings("unchecked")
        List<PaymentVerificationResponseDTO> myClaims =
                (List<PaymentVerificationResponseDTO>) debtorResult.getModelAndView().getModel().get("myClaims");
        assertEquals(42L, myClaims.get(0).getId());

        MvcResult receiverResult = mvc.perform(get("/verifications").session(sessionFor("mufliha", "mufliha")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("pendingForMe", hasSize(1)))
                .andReturn();

        @SuppressWarnings("unchecked")
        List<PaymentVerificationResponseDTO> pending =
                (List<PaymentVerificationResponseDTO>) receiverResult.getModelAndView().getModel().get("pendingForMe");
        assertEquals(42L, pending.get(0).getId());
        assertTrue(pending.get(0).isCanConfirm());
        assertTrue(pending.get(0).isCanReject());
    }

    @Test
    void submitClaim_invalidRequestOrDuplicateClaim_showsErrorFlashMessageAcrossRedirect() throws Exception {
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", new byte[]{1, 2, 3});

        // Bean validation failure (missing paymentMethod)
        mvc.perform(multipart("/verifications/submit")
                        .file(file)
                        .param("fromUserId", "Afifa")
                        .param("toUserId", "Mufliha")
                        .param("amount", "100.00")
                        .param("paymentDate", "2026-06-10")
                        .param("paymentMethod", "")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attributeExists("errorMessage"));

        // Duplicate active claim
        when(verificationService.createVerificationRequest(
                anyString(), anyString(), anyString(), any(), any(), anyString(), any(), any(), any()))
                .thenThrow(new ActiveClaimConflictException("An active payment claim already exists."));

        mvc.perform(multipart("/verifications/submit")
                        .file(file)
                        .param("fromUserId", "Afifa")
                        .param("toUserId", "Mufliha")
                        .param("amount", "100.00")
                        .param("paymentDate", "2026-06-10")
                        .param("paymentMethod", "bKash")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attribute("errorMessage", "An active payment claim already exists."));
    }

    @Test
    void submitClaim_accountHoldOrSuspension_propagatesClearFlashErrorAcrossRedirect() throws Exception {
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", new byte[]{1, 2, 3});

        when(verificationService.createVerificationRequest(
                anyString(), anyString(), anyString(), any(), any(), anyString(), any(), any(), any()))
                .thenThrow(new IllegalStateException("This account is suspended while an admin reviews it."));

        mvc.perform(multipart("/verifications/submit")
                        .file(file)
                        .param("fromUserId", "Afifa")
                        .param("toUserId", "Mufliha")
                        .param("amount", "100.00")
                        .param("paymentDate", "2026-06-10")
                        .param("paymentMethod", "bKash")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attribute("errorMessage",
                        "This account is suspended while an admin reviews it."));
    }

    @Test
    void submitClaim_userDisplayNameWithSpacesAndSpecialChars_redirectsSafelyWithFlashMessage() throws Exception {
        MockHttpSession specialSession = sessionFor("afifa.k", "Afifa & Kabir");
        MockMultipartFile file = new MockMultipartFile("file", "receipt.png", "image/png", new byte[]{1, 2, 3});

        PaymentVerification saved = sampleClaim(77L, "Afifa & Kabir", "Mufliha", VerificationStatus.PENDING);
        when(verificationService.createVerificationRequest(
                eq("group_01"), eq("Afifa & Kabir"), eq("Mufliha"), any(), any(), eq("Cash"), any(), any(), any()))
                .thenReturn(saved);

        mvc.perform(multipart("/verifications/submit")
                        .file(file)
                        .param("fromUserId", "Afifa & Kabir")
                        .param("toUserId", "Mufliha")
                        .param("amount", "120.00")
                        .param("paymentDate", "2026-06-10")
                        .param("paymentMethod", "Cash")
                        .session(specialSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attributeExists("successMessage"));
    }

    @Test
    void postActions_confirmRejectDisputeAdminResolve_useSessionIdentityAndBlockSpoofing() throws Exception {
        MockHttpSession muflihaSession = sessionFor("mufliha", "Mufliha");
        MockHttpSession afifaSession = sessionFor("afifa", "Afifa");

        PaymentVerification confirmed = sampleClaim(10L, "Afifa", "Mufliha", VerificationStatus.CONFIRMED);
        when(verificationService.confirmPayment(10L, "Mufliha")).thenReturn(confirmed);

        mvc.perform(post("/verifications/10/confirm").session(muflihaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/verifications"))
                .andExpect(flash().attribute("successMessage", containsString("Payment confirmed!")));

        // Impersonation attempt via currentUser param on reject is blocked
        mvc.perform(post("/verifications/10/reject")
                        .param("currentUser", "Sayma")
                        .param("rejectionReason", "Wrong receipt")
                        .session(muflihaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("errorMessage", containsString("Access denied")));
        verify(verificationService, never()).rejectPayment(anyLong(), eq("Sayma"), anyString());

        // Dispute by Afifa
        PaymentVerification disputed = sampleClaim(11L, "Afifa", "Mufliha", VerificationStatus.DISPUTED);
        when(verificationService.disputeRejection(11L, "Afifa", "Bank transfer cleared")).thenReturn(disputed);
        mvc.perform(post("/verifications/11/dispute")
                        .param("disputeReason", "Bank transfer cleared")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMessage", containsString("Rejection disputed")));

        // Admin resolve by Afifa
        PaymentVerification resolved = sampleClaim(11L, "Afifa", "Mufliha", VerificationStatus.RESOLVED_CONFIRMED);
        when(verificationService.adminResolve(11L, "Afifa", "CONFIRM", "Verified")).thenReturn(resolved);
        mvc.perform(post("/verifications/11/admin-resolve")
                        .param("decision", "CONFIRM")
                        .param("adminNote", "Verified")
                        .session(afifaSession))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("successMessage", containsString("approved and settled")));
    }

    @Test
    void streamEvidence_enforcesSessionIdentityAndAuthorization() throws Exception {
        PaymentVerification pv = sampleClaim(12L, "Afifa", "Mufliha", VerificationStatus.PENDING);
        when(verificationService.getVerificationById(12L)).thenReturn(pv);
        when(verificationService.loadEvidenceResource(12L, "Afifa"))
                .thenReturn(new ByteArrayResource(new byte[]{1, 2, 3}));

        mvc.perform(get("/verifications/12/evidence").session(sessionFor("afifa", "Afifa")))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        // Spoofed currentUser query param gets 403
        mvc.perform(get("/verifications/12/evidence")
                        .param("currentUser", "Mufliha")
                        .session(sessionFor("afifa", "Afifa")))
                .andExpect(status().isForbidden());

        // Anonymous request gets 403
        mvc.perform(get("/verifications/12/evidence"))
                .andExpect(status().isForbidden());
    }
}
