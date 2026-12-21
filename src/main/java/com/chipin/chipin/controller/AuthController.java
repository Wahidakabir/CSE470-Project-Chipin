package com.chipin.chipin.controller;

import com.chipin.chipin.model.AppUser;
import com.chipin.chipin.service.AuthService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/")
    public String root(HttpSession session) {
        if (session.getAttribute(CurrentUserAdvice.SESSION_USERNAME) != null) {
            return "redirect:/dashboard";
        }
        return "redirect:/login";
    }

    @GetMapping("/login")
    public String loginPage(HttpSession session) {
        if (session.getAttribute(CurrentUserAdvice.SESSION_USERNAME) != null) {
            return "redirect:/dashboard";
        }
        return "login";
    }

    @PostMapping("/login")
    public String doLogin(@RequestParam String gmail,
                          @RequestParam String password,
                          HttpSession session,
                          RedirectAttributes ra) {
        return authService.authenticate(gmail, password)
                .map(user -> {
                    storeSession(session, user);
                    ra.addFlashAttribute("successMessage", "Welcome back, " + user.getDisplayName() + "!");
                    return "redirect:/dashboard";
                })
                .orElseGet(() -> {
                    ra.addFlashAttribute("errorMessage", "Invalid Gmail or password.");
                    return "redirect:/login";
                });
    }

    @GetMapping("/register")
    public String registerPage(HttpSession session) {
        if (session.getAttribute(CurrentUserAdvice.SESSION_USERNAME) != null) {
            return "redirect:/dashboard";
        }
        return "register";
    }

    @PostMapping("/register")
    public String doRegister(@RequestParam String gmail,
                             @RequestParam String password,
                             @RequestParam String confirmPassword,
                             @RequestParam(required = false) String displayName,
                             @RequestParam(required = false) String groupName,
                             HttpSession session,
                             RedirectAttributes ra) {
        if (!password.equals(confirmPassword)) {
            ra.addFlashAttribute("errorMessage", "The two passwords do not match.");
            return "redirect:/register";
        }
        try {
            AppUser created = authService.registerWithGmail(gmail, password, displayName, groupName);
            storeSession(session, created);
            ra.addFlashAttribute("successMessage", "Account created for " + created.getDisplayName() + ".");
            return "redirect:/dashboard";
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
            return "redirect:/register";
        }
    }

    @PostMapping("/logout")
    public String logout(HttpSession session, RedirectAttributes ra) {
        session.invalidate();
        ra.addFlashAttribute("successMessage", "You have been signed out.");
        return "redirect:/login";
    }

    private void storeSession(HttpSession session, AppUser user) {
        session.removeAttribute(com.chipin.chipin.config.AdminAuthInterceptor.SESSION_ADMIN);
        session.setAttribute(CurrentUserAdvice.SESSION_USERNAME, user.getUsername());
        session.setAttribute(CurrentUserAdvice.SESSION_GMAIL, user.getGmail());
        session.setAttribute(CurrentUserAdvice.SESSION_DISPLAY_NAME, user.getDisplayName());
        session.setAttribute(CurrentUserAdvice.SESSION_GROUP_ID, user.getGroupId());
    }
}