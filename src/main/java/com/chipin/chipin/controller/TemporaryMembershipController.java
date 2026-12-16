package com.chipin.chipin.controller;

import com.chipin.chipin.model.TemporaryMembership;
import com.chipin.chipin.service.TemporaryMembershipService;
import jakarta.servlet.http.HttpSession;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Controller
@RequestMapping("/temp-members")
public class TemporaryMembershipController {

    private final TemporaryMembershipService service;
    private final CurrentUserAdvice userAdvice;

    public TemporaryMembershipController(TemporaryMembershipService service, CurrentUserAdvice userAdvice) {
        this.service = service;
        this.userAdvice = userAdvice;
    }

    @GetMapping
    public String viewPage(HttpSession session, Model model) {
        String currentUser = userAdvice.resolveCurrentUser(session);
        String workspaceId = userAdvice.resolveGroupId(session);
        List<TemporaryMembership> memberships = service.getMemberships(workspaceId);
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", List.of(currentUser));
        model.addAttribute("memberships", memberships);
        model.addAttribute("today", LocalDate.now());
        return "temp-members";
    }

    @PostMapping("/add")
    public String addMember(HttpSession session,
                            @RequestParam String memberName,
                            @RequestParam String eventLabel,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                            @RequestParam(defaultValue = "0.00") BigDecimal finalBalance,
                            RedirectAttributes ra) {
        try {
            service.addTemporaryMember(userAdvice.resolveGroupId(session), memberName, eventLabel, startDate, endDate, finalBalance);
            ra.addFlashAttribute("successMessage", "Temporary member '" + memberName + "' added.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/temp-members";
    }

    @PostMapping("/{id}/settle-archive")
    public String settleAndArchive(@PathVariable Long id,
                                   @RequestParam(required = false) BigDecimal finalBalance,
                                   @RequestParam(defaultValue = "true") boolean archiveNow,
                                   RedirectAttributes ra) {
        try {
            service.updateBalanceAndArchive(id, finalBalance, archiveNow);
            ra.addFlashAttribute("successMessage", archiveNow ? "Membership settled and archived." : "Final balance updated.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/temp-members";
    }
}