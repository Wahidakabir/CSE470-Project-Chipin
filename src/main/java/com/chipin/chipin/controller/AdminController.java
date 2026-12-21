package com.chipin.chipin.controller;

import com.chipin.chipin.config.AdminAuthInterceptor;
import com.chipin.chipin.service.AdminAccounts;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AdminController {

    private final AdminAccounts admins;

    public AdminController(AdminAccounts admins) {
        this.admins = admins;
    }

    @GetMapping("/admin/login")
    public String loginPage() {
        return "admin-login";
    }

    @PostMapping("/admin/login")
    public String login(@RequestParam String username, @RequestParam String password,
                        HttpServletRequest request, RedirectAttributes redirect) {
        return admins.login(username, password)
                .map(name -> {
                    // A fresh session, so an admin is never also signed in as a user.
                    request.getSession().invalidate();
                    request.getSession(true).setAttribute(AdminAuthInterceptor.SESSION_ADMIN, name);
                    return "redirect:/anomalies";
                })
                .orElseGet(() -> {
                    redirect.addFlashAttribute("errorMessage",
                            "Invalid admin login, or too many attempts. Try again later.");
                    return "redirect:/admin/login";
                });
    }

    @PostMapping("/admin/logout")
    public String logout(HttpServletRequest request) {
        request.getSession().invalidate();
        return "redirect:/admin/login";
    }
}
