package com.chipin.chipin.service;

import com.chipin.chipin.model.Conversion;
import com.chipin.chipin.model.ConversionCap;
import com.chipin.chipin.model.ConversionQuote;
import com.chipin.chipin.model.QuoteStatus;
import com.chipin.chipin.model.RecordType;
import com.chipin.chipin.model.TrustLevel;
import com.chipin.chipin.repository.ConversionCapRepository;
import com.chipin.chipin.repository.ConversionQuoteRepository;
import com.chipin.chipin.repository.ConversionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

/**
 * Feature 19: converts green credits into the in-app BDT balance.
 * A quote locks the rate for 60 seconds. Confirming spends the credits, adds the BDT,
 * and writes the conversion in one transaction. Caps are checked again inside the confirm.
 */
@Service
public class ConversionService {

    public static final int MIN_CREDITS = 10;
    public static final BigDecimal FEE_RATE = new BigDecimal("0.02");
    public static final int QUOTE_SECONDS = 60;
    private static final String GROUP_ID = "group_01";

    // Optional: null in unit tests, where the lock is simply skipped (same as DebtSimplificationService).
    @PersistenceContext
    private EntityManager entityManager;

    private final ConversionQuoteRepository quotes;
    private final ConversionRepository conversions;
    private final ConversionCapRepository caps;
    private final BdtWalletService wallet;
    private final GreenCreditService credits;
    private final ConversionRateService rates;
    private final TrustService trust;
    private final AccountStatusService accounts;
    private final AnomalyEngine anomalies;

    public ConversionService(ConversionQuoteRepository quotes, ConversionRepository conversions,
                             ConversionCapRepository caps, BdtWalletService wallet, GreenCreditService credits,
                             ConversionRateService rates, TrustService trust, AccountStatusService accounts,
                             AnomalyEngine anomalies) {
        this.quotes = quotes;
        this.conversions = conversions;
        this.caps = caps;
        this.wallet = wallet;
        this.credits = credits;
        this.rates = rates;
        this.trust = trust;
        this.accounts = accounts;
        this.anomalies = anomalies;
    }

    // ---------- Quote ----------

    @Transactional
    public ConversionQuote requestQuote(String userId, int creditsWanted, LocalDateTime now) {
        requireUser(userId);
        accounts.requireCanUseFeatures(userId);
        if (creditsWanted < MIN_CREDITS) {
            throw new IllegalArgumentException("The minimum conversion is " + MIN_CREDITS + " credits.");
        }
        checkCaps(userId, creditsWanted, now);

        BigDecimal rate = rates.currentRate(now);
        BigDecimal fee = BigDecimal.valueOf(creditsWanted).multiply(FEE_RATE).setScale(2, RoundingMode.HALF_UP);
        BigDecimal net = BigDecimal.valueOf(creditsWanted).subtract(fee);
        // Rounded DOWN to paisa. The leftover fraction stays with the platform.
        BigDecimal bdt = net.multiply(rate).setScale(2, RoundingMode.DOWN);

        ConversionQuote q = new ConversionQuote();
        q.setUserId(userId);
        q.setCreditsRequested(creditsWanted);
        q.setFeeCredits(fee);
        q.setRateUsed(rate);
        q.setBdtToReceive(bdt);
        q.setCreatedAt(now);
        q.setExpiresAt(now.plusSeconds(QUOTE_SECONDS));
        q.setStatus(QuoteStatus.OPEN);
        return quotes.save(q);
    }

    // ---------- Confirm ----------

    @Transactional
    public Conversion confirm(Long quoteId, String userId, LocalDateTime now) {
        requireUser(userId);
        lockMember(userId);

        ConversionQuote q = quotes.findById(quoteId)
                .orElseThrow(() -> new IllegalArgumentException("Quote not found."));
        if (!q.getUserId().equals(userId)) {
            throw new SecurityException("This quote belongs to another member.");
        }
        // Second confirm: return the existing conversion. Nothing is posted again.
        if (q.getStatus() == QuoteStatus.CONFIRMED) {
            return conversions.findByQuoteId(quoteId)
                    .orElseThrow(() -> new IllegalStateException("This quote is confirmed but has no record."));
        }
        if (now.isAfter(q.getExpiresAt())) {
            throw new IllegalStateException("Quote expired, request a new one.");
        }
        accounts.requireCanUseFeatures(userId);
        checkCaps(userId, q.getCreditsRequested(), now);

        BigDecimal net = BigDecimal.valueOf(q.getCreditsRequested()).subtract(q.getFeeCredits());
        credits.spend(userId, net, "CONVERSION");
        if (q.getFeeCredits().signum() > 0) {
            credits.spend(userId, q.getFeeCredits(), "CONVERSION_FEE");
        }
        wallet.post(userId, q.getBdtToReceive(),
                "Converted " + q.getCreditsRequested() + " green credits (fee " + q.getFeeCredits() + " credits).",
                quoteId);

        Conversion c = new Conversion();
        c.setQuoteId(q.getId());
        c.setUserId(userId);
        c.setCreditsSpent(q.getCreditsRequested());
        c.setFeeCredits(q.getFeeCredits());
        c.setRateUsed(q.getRateUsed());
        c.setBdtReceived(q.getBdtToReceive());
        c.setConvertedAt(now);
        c = conversions.save(c);

        q.setStatus(QuoteStatus.CONFIRMED);
        quotes.save(q);

        anomalies.runFor(new RuleContext(RecordType.CONVERSION, c.getId(), GROUP_ID, now));
        return c;
    }

    // ---------- Reading ----------

    @Transactional(readOnly = true)
    public ConversionQuote quoteFor(String userId, Long quoteId) {
        return quotes.findById(quoteId)
                .filter(q -> q.getUserId().equals(userId))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<Conversion> historyFor(String userId) {
        return conversions.findByUserIdOrderByIdDesc(userId);
    }

    @Transactional(readOnly = true)
    public ConversionCap capFor(String userId) {
        TrustLevel tier = trust.tierOf(userId);
        return caps.findByTier(tier.name())
                .orElseThrow(() -> new IllegalStateException("No conversion cap is set for " + tier.getDisplayName() + "."));
    }

    @Transactional(readOnly = true)
    public int creditsUsedOn(String userId, LocalDate day) {
        int total = 0;
        for (Conversion c : conversions.findByUserIdOrderByIdDesc(userId)) {
            if (c.getConvertedAt().toLocalDate().equals(day)) {
                total += c.getCreditsSpent();
            }
        }
        return total;
    }

    @Transactional(readOnly = true)
    public int creditsUsedInMonth(String userId, YearMonth month) {
        int total = 0;
        for (Conversion c : conversions.findByUserIdOrderByIdDesc(userId)) {
            if (YearMonth.from(c.getConvertedAt()).equals(month)) {
                total += c.getCreditsSpent();
            }
        }
        return total;
    }

    // ---------- Helpers ----------

    // Caps are checked against confirmed conversions only. The confirm repeats the check under the lock.
    private void checkCaps(String userId, int creditsWanted, LocalDateTime now) {
        ConversionCap cap = capFor(userId);
        int day = creditsUsedOn(userId, now.toLocalDate());
        if (day + creditsWanted > cap.getDailyCredits()) {
            throw new IllegalStateException("Daily limit reached: you have used " + day + " of "
                    + cap.getDailyCredits() + " credits today.");
        }
        int month = creditsUsedInMonth(userId, YearMonth.from(now));
        if (month + creditsWanted > cap.getMonthlyCredits()) {
            throw new IllegalStateException("Monthly limit reached: you have used " + month + " of "
                    + cap.getMonthlyCredits() + " credits this month.");
        }
    }

    // One conversion at a time per member, so the cap sum and the spend cannot interleave.
    private void lockMember(String userId) {
        if (entityManager == null) {
            return;
        }
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:key))")
                .setParameter("key", "conversion:" + userId)
                .getSingleResult();
    }

    private void requireUser(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("Choose a member.");
        }
    }
}