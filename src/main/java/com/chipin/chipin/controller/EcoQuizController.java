package com.chipin.chipin.controller;

import com.chipin.chipin.service.EcoQuizService;
import com.chipin.chipin.service.QuizResult;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDateTime;

// Feature 16: Eco Quiz and Green Credits. The member is always the logged-in user.
@Controller
@RequestMapping("/eco-quiz")
public class EcoQuizController {

    private final EcoQuizService quizService;
    private final CurrentUserAdvice userAdvice;

    public EcoQuizController(EcoQuizService quizService, CurrentUserAdvice userAdvice) {
        this.quizService = quizService;
        this.userAdvice = userAdvice;
    }

    @GetMapping
    public String viewQuizPage(HttpSession session, Model model) {
        String me = userAdvice.resolveCurrentUser(session);
        model.addAttribute("view", quizService.buildView(me, LocalDateTime.now()));
        model.addAttribute("currentUser", me);
        return "eco-quiz";
    }

    @PostMapping("/new-session")
    public String newSession(HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            quizService.startSession(userAdvice.resolveCurrentUser(session), LocalDateTime.now());
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/eco-quiz";
    }

    @PostMapping("/attempts/{attemptId}/start")
    public String start(@PathVariable Long attemptId, HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            quizService.startQuestion(attemptId, userAdvice.resolveCurrentUser(session), LocalDateTime.now());
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/eco-quiz";
    }

    @PostMapping("/attempts/{attemptId}/answer")
    public String answer(@PathVariable Long attemptId, @RequestParam int choice,
                         HttpSession session, RedirectAttributes redirectAttributes) {
        try {
            QuizResult result = quizService.submitAnswer(attemptId, userAdvice.resolveCurrentUser(session),
                    choice, LocalDateTime.now());
            redirectAttributes.addFlashAttribute("successMessage", result.correct()
                    ? "Correct! You earned " + result.credits() + " green credits."
                    : "Not this time. No credits for this question.");
        } catch (IllegalArgumentException | IllegalStateException e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/eco-quiz";
    }
}