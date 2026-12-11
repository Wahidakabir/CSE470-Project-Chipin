package com.chipin.chipin;

import com.chipin.chipin.model.Conversion;
import com.chipin.chipin.model.ConversionCap;
import com.chipin.chipin.model.ConversionQuote;
import com.chipin.chipin.model.ConversionRate;
import com.chipin.chipin.model.TrustLevel;
import com.chipin.chipin.repository.BdtWalletEntryRepository;
import com.chipin.chipin.repository.ConversionCapRepository;
import com.chipin.chipin.repository.ConversionQuoteRepository;
import com.chipin.chipin.repository.ConversionRateRepository;
import com.chipin.chipin.repository.ConversionRepository;
import com.chipin.chipin.repository.CreditTransactionRepository;
import com.chipin.chipin.service.AccountStatusService;
import com.chipin.chipin.service.AnomalyEngine;
import com.chipin.chipin.service.BdtWalletService;
import com.chipin.chipin.service.ConversionRateService;
import com.chipin.chipin.service.ConversionService;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.TrustService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import com.chipin.chipin.support.InMemoryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class ConversionServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 11, 12, 0);

    private final ConversionRateRepository rateRepo = InMemoryRepository.create(ConversionRateRepository.class);
    private final ConversionCapRepository capRepo = InMemoryRepository.create(ConversionCapRepository.class);
    private final ConversionQuoteRepository quoteRepo = InMemoryRepository.create(ConversionQuoteRepository.class);
    private final ConversionRepository conversionRepo = InMemoryRepository.create(ConversionRepository.class);
    private final BdtWalletEntryRepository walletRepo = InMemoryRepository.create(BdtWalletEntryRepository.class);
    private final GreenCreditService credits = new GreenCreditService(InMemoryRepository.create(CreditTransactionRepository.class));
    private final BdtWalletService wallet = new BdtWalletService(walletRepo);
    private final VerificationAuthorizationService auth = mock(VerificationAuthorizationService.class);
    private final ConversionRateService rates = new ConversionRateService(rateRepo, auth);
    private final TrustService trust = mock(TrustService.class);
    private final AccountStatusService accounts = mock(AccountStatusService.class);
    private final AnomalyEngine anomalies = mock(AnomalyEngine.class);
    private final ConversionService service = new ConversionService(quoteRepo, conversionRepo, capRepo, wallet,
            credits, rates, trust, accounts, anomalies);

    ConversionServiceTest() {
        ConversionRate seeded = new ConversionRate();
        seeded.setRateBdtPerCredit(new BigDecimal("1.0000"));
        seeded.setEffectiveFrom(LocalDateTime.of(2026, 1, 1, 0, 0));
        seeded.setSetBy("system");
        seeded.setCreatedAt(seeded.getEffectiveFrom());
        rateRepo.save(seeded);

        ConversionCap newTier = new ConversionCap();
        newTier.setTier("NEW");
        newTier.setDailyCredits(100);
        newTier.setMonthlyCredits(500);
        capRepo.save(newTier);

        when(trust.tierOf(anyString())).thenReturn(TrustLevel.NEW);
        credits.award("Afifa", new BigDecimal("500"), "TEST");
    }

    @Test
    void feeAndRoundingAreExact() {
        ConversionQuote q = service.requestQuote("Afifa", 100, NOW);

        assertEquals(0, new BigDecimal("2.00").compareTo(q.getFeeCredits()));
        assertEquals(0, new BigDecimal("98.00").compareTo(q.getBdtToReceive()));
    }

    @Test
    void theBdtIsRoundedDownToPaisa() {
        rates.setRate("Afifa", new BigDecimal("1.2345"), NOW);

        ConversionQuote q = service.requestQuote("Afifa", 100, NOW);

        // 98 credits x 1.2345 = 120.981 -> 120.98 (the 0.001 stays with the platform)
        assertEquals(0, new BigDecimal("120.98").compareTo(q.getBdtToReceive()));
    }

    @Test
    void anExpiredQuoteIsRejected() {
        ConversionQuote q = service.requestQuote("Afifa", 100, NOW);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> service.confirm(q.getId(), "Afifa", NOW.plusSeconds(61)));

        assertTrue(ex.getMessage().contains("expired"));
        assertEquals(0, new BigDecimal("500.00").compareTo(credits.balanceOf("Afifa")));
        assertEquals(0, wallet.balanceOf("Afifa").compareTo(BigDecimal.ZERO));
    }

    @Test
    void confirmingTwicePostsOnce() {
        ConversionQuote q = service.requestQuote("Afifa", 100, NOW);

        Conversion first = service.confirm(q.getId(), "Afifa", NOW.plusSeconds(5));
        Conversion second = service.confirm(q.getId(), "Afifa", NOW.plusSeconds(6));

        assertEquals(first.getId(), second.getId());
        assertEquals(0, new BigDecimal("400.00").compareTo(credits.balanceOf("Afifa")));
        assertEquals(0, new BigDecimal("98.00").compareTo(wallet.balanceOf("Afifa")));
    }

    @Test
    void theDailyCapIsCheckedWhenTheQuoteIsRequested() {
        ConversionQuote first = service.requestQuote("Afifa", 60, NOW);
        service.confirm(first.getId(), "Afifa", NOW.plusSeconds(1));

        assertThrows(IllegalStateException.class, () -> service.requestQuote("Afifa", 50, NOW.plusMinutes(1)));
    }

    @Test
    void theDailyCapIsCheckedAgainWhenConfirming() {
        // Two quotes are both valid before either is confirmed. The second must still be refused at confirm.
        ConversionQuote first = service.requestQuote("Afifa", 60, NOW);
        ConversionQuote second = service.requestQuote("Afifa", 50, NOW);
        service.confirm(first.getId(), "Afifa", NOW.plusSeconds(5));

        assertThrows(IllegalStateException.class, () -> service.confirm(second.getId(), "Afifa", NOW.plusSeconds(6)));
        assertEquals(0, new BigDecimal("440.00").compareTo(credits.balanceOf("Afifa")));
    }

    @Test
    void aRateChangeAfterTheQuoteDoesNotAlterIt() {
        ConversionQuote q = service.requestQuote("Afifa", 100, NOW);
        rates.setRate("Afifa", new BigDecimal("2.0000"), NOW.plusSeconds(10));

        Conversion c = service.confirm(q.getId(), "Afifa", NOW.plusSeconds(20));

        assertEquals(0, new BigDecimal("98.00").compareTo(c.getBdtReceived()));
        assertEquals(0, new BigDecimal("1.0000").compareTo(c.getRateUsed()));
    }

    @Test
    void aSuspendedMemberCannotRequestAQuote() {
        doThrow(new IllegalStateException("This account is suspended while an admin reviews it."))
                .when(accounts).requireCanUseFeatures("Afifa");

        assertThrows(IllegalStateException.class, () -> service.requestQuote("Afifa", 100, NOW));
    }

    @Test
    void belowTheMinimumIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.requestQuote("Afifa", 5, NOW));
    }
}