package com.chipin.chipin.controller;

import com.chipin.chipin.model.ConversionQuote;
import com.chipin.chipin.service.BdtWalletService;
import com.chipin.chipin.service.ConversionRateService;
import com.chipin.chipin.service.ConversionService;
import com.chipin.chipin.service.GreenCreditService;
import com.chipin.chipin.service.VerificationAuthorizationService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

// Feature 19: the conversion page. Every decision is made by services.
@Controller
@RequestMapping("/conversion")
public class ConversionController {

    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final ConversionService conversions;
    private final ConversionRateService rates;
    private final GreenCreditService credits;
    private final BdtWalletService wallet;
    private final VerificationAuthorizationService auth;

    public ConversionController(ConversionService conversions, ConversionRateService rates,
                                GreenCreditService credits, BdtWalletService wallet,
                                VerificationAuthorizationService auth) {
        this.conversions = conversions;
        this.rates = rates;
        this.credits = credits;
        this.wallet = wallet;
        this.auth = auth;
    }

    @GetMapping
    public String page(@RequestParam(defaultValue = "Mufliha") String currentUser,
                       @RequestParam(required = false) Long quoteId, Model model) {
        LocalDateTime now = LocalDateTime.now();
        ConversionQuote quote = quoteId == null ? null : conversions.quoteFor(currentUser, quoteId);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        model.addAttribute("isAdmin", auth.isAdmin(currentUser));
        model.addAttribute("greenBalance", credits.balanceOf(currentUser));
        model.addAttribute("bdtBalance", wallet.balanceOf(currentUser));
        model.addAttribute("rate", rates.currentRate(now));
        model.addAttribute("feePercent", ConversionService.FEE_RATE.movePointRight(2).stripTrailingZeros().toPlainString());
        model.addAttribute("minCredits", ConversionService.MIN_CREDITS);
        model.addAttribute("cap", conversions.capFor(currentUser));
        model.addAttribute("dailyUsed", conversions.creditsUsedOn(currentUser, now.toLocalDate()));
        model.addAttribute("monthlyUsed", conversions.creditsUsedInMonth(currentUser, YearMonth.from(now)));
        model.addAttribute("history", conversions.historyFor(currentUser));
        model.addAttribute("quote", quote);
        model.addAttribute("quoteExpired", quote != null && quote.getStatus().name().equals("OPEN")
                && now.isAfter(quote.getExpiresAt()));
        return "conversion";
    }

    @PostMapping("/quote")
    public String quote(@RequestParam String currentUser, @RequestParam int credits, RedirectAttributes redirect) {
        try {
            ConversionQuote q = conversions.requestQuote(currentUser, credits, LocalDateTime.now());
            return "redirect:/conversion?currentUser=" + currentUser + "&quoteId=" + q.getId();
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/conversion?currentUser=" + currentUser;
    }

    @PostMapping("/confirm")
    public String confirm(@RequestParam String currentUser, @RequestParam Long quoteId, RedirectAttributes redirect) {
        try {
            var c = conversions.confirm(quoteId, currentUser, LocalDateTime.now());
            redirect.addFlashAttribute("successMessage", "Converted " + c.getCreditsSpent()
                    + " credits into ৳" + c.getBdtReceived() + " in your in-app balance.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/conversion?currentUser=" + currentUser;
    }

    @PostMapping("/rate")
    public String setRate(@RequestParam String currentUser, @RequestParam BigDecimal rate, RedirectAttributes redirect) {
        try {
            rates.setRate(currentUser, rate, LocalDateTime.now());
            redirect.addFlashAttribute("successMessage", "New rate saved. Existing conversions keep their old rate.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/conversion?currentUser=" + currentUser;
    }
}