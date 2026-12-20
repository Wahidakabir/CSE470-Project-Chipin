package com.chipin.chipin.controller;

import com.chipin.chipin.dto.PlannerComparison;
import com.chipin.chipin.dto.PlannerResult;
import com.chipin.chipin.model.PlannerScenario;
import com.chipin.chipin.model.PlannerScenario.Compounding;
import com.chipin.chipin.model.PlannerScenario.RateMode;
import com.chipin.chipin.service.PlannerService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

// Feature 20: Loan and Savings Planner. The owner is always the logged-in member.
@Controller
@RequestMapping("/planner")
public class PlannerController {

    private final PlannerService planner;
    private final CurrentUserAdvice userAdvice;

    public PlannerController(PlannerService planner, CurrentUserAdvice userAdvice) {
        this.planner = planner;
        this.userAdvice = userAdvice;
    }

    @GetMapping
    public String list(HttpSession session, Model model) {
        String me = userAdvice.resolveCurrentUser(session);
        List<PlannerResult> results = planner.listFor(me);
        model.addAttribute("results", results);
        model.addAttribute("currentUser", me);
        return "planner";
    }

    @PostMapping("/create")
    public String create(@RequestParam PlannerScenario.Type type, @RequestParam String name,
                         @RequestParam BigDecimal amount, @RequestParam BigDecimal annualRatePercent,
                         @RequestParam int months,
                         @RequestParam(defaultValue = "REDUCING") RateMode rateMode,
                         @RequestParam(defaultValue = "0") BigDecimal extraPayment,
                         @RequestParam(defaultValue = "MONTHLY") Compounding compounding,
                         HttpSession session, RedirectAttributes redirect) {
        try {
            PlannerScenario s = planner.create(userAdvice.resolveCurrentUser(session), name, type,
                    amount, annualRatePercent, months, rateMode, extraPayment, compounding);
            redirect.addFlashAttribute("successMessage", "Scenario '" + s.getName() + "' saved.");
            return "redirect:/planner/" + s.getId();
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/planner";
        }
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, HttpSession session, Model model, RedirectAttributes redirect) {
        String me = userAdvice.resolveCurrentUser(session);
        try {
            model.addAttribute("result", planner.resultFor(id, me));
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/planner";
        }
        model.addAttribute("currentUser", me);
        return "planner-detail";
    }

    @PostMapping("/{id}/update")
    public String update(@PathVariable Long id, @RequestParam String name, @RequestParam BigDecimal amount,
                         @RequestParam BigDecimal annualRatePercent, @RequestParam int months,
                         @RequestParam(defaultValue = "REDUCING") RateMode rateMode,
                         @RequestParam(defaultValue = "0") BigDecimal extraPayment,
                         @RequestParam(defaultValue = "MONTHLY") Compounding compounding,
                         HttpSession session, RedirectAttributes redirect) {
        try {
            planner.update(id, userAdvice.resolveCurrentUser(session), name, amount, annualRatePercent,
                    months, rateMode, extraPayment, compounding);
            redirect.addFlashAttribute("successMessage", "Scenario updated.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/planner/" + id;
    }

    @PostMapping("/{id}/copy")
    public String copy(@PathVariable Long id, HttpSession session, RedirectAttributes redirect) {
        try {
            PlannerScenario c = planner.copy(id, userAdvice.resolveCurrentUser(session));
            redirect.addFlashAttribute("successMessage", "Copied. Change a number and compare the two.");
            return "redirect:/planner/" + c.getId();
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/planner";
        }
    }

    @PostMapping("/{id}/archive")
    public String archive(@PathVariable Long id, HttpSession session, RedirectAttributes redirect) {
        try {
            planner.archive(id, userAdvice.resolveCurrentUser(session));
            redirect.addFlashAttribute("successMessage", "Scenario archived.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/planner";
    }

    @PostMapping("/{id}/restore")
    public String restore(@PathVariable Long id, HttpSession session, RedirectAttributes redirect) {
        try {
            planner.restore(id, userAdvice.resolveCurrentUser(session));
            redirect.addFlashAttribute("successMessage", "Scenario restored.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/planner";
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id, HttpSession session, RedirectAttributes redirect) {
        try {
            planner.delete(id, userAdvice.resolveCurrentUser(session));
            redirect.addFlashAttribute("successMessage", "Scenario deleted.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/planner";
    }

    @GetMapping("/{id}/csv")
    public ResponseEntity<byte[]> csv(@PathVariable Long id, HttpSession session) {
        try {
            String text = planner.csvFor(id, userAdvice.resolveCurrentUser(session));
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"planner-" + id + ".csv\"")
                    .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                    .body(text.getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "/planner").build();
        }
    }

    @GetMapping("/compare")
    public String compare(@RequestParam Long a, @RequestParam Long b, HttpSession session,
                          Model model, RedirectAttributes redirect) {
        String me = userAdvice.resolveCurrentUser(session);
        try {
            PlannerComparison comparison = planner.compare(a, b, me);
            model.addAttribute("comparison", comparison);
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/planner";
        }
        model.addAttribute("currentUser", me);
        return "planner-compare";
    }
}