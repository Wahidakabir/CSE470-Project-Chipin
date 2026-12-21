package com.chipin.chipin.controller;

import com.chipin.chipin.service.PasswordResetService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PasswordResetController {

    private static final String RESET_EMAIL = "passwordResetEmail";

    private final PasswordResetService resetService;

    public PasswordResetController(PasswordResetService resetService) {
        this.resetService = resetService;
    }

    @GetMapping("/forgot-password")
    public String forgotPage() {
        return "forgot-password";
    }

    @PostMapping("/forgot-password")
    public String sendCode(@RequestParam String gmail, HttpSession session, RedirectAttributes ra) {
        resetService.requestCode(gmail);
        session.setAttribute(RESET_EMAIL, gmail.trim());
        ra.addFlashAttribute("successMessage", "If an account exists for that address, a code has been emailed to it.");
        return "redirect:/reset-password";
    }

    @GetMapping("/reset-password")
    public String resetPage(HttpSession session) {
        return session.getAttribute(RESET_EMAIL) == null ? "redirect:/forgot-password" : "reset-password";
    }

    @PostMapping("/reset-password")
    public String reset(@RequestParam String code,
                        @RequestParam String password,
                        @RequestParam String confirmPassword,
                        HttpSession session,
                        RedirectAttributes ra) {
        String gmail = (String) session.getAttribute(RESET_EMAIL);
        if (gmail == null) {
            return "redirect:/forgot-password";
        }
        try {
            if (!password.equals(confirmPassword)) {
                throw new IllegalArgumentException("The two passwords do not match.");
            }
            resetService.resetPassword(gmail, code, password);
        } catch (IllegalArgumentException e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/reset-password";
        }
        session.removeAttribute(RESET_EMAIL);
        ra.addFlashAttribute("successMessage", "Password changed. Log in with your new password.");
        return "redirect:/login";
    }
}
