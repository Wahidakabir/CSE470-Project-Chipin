package com.chipin.chipin.controller;

import com.chipin.chipin.service.TrustService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

// Feature 17: read-only page. A member can only see their own history.
@Controller
@RequestMapping("/trust")
public class TrustController {

    private final TrustService trustService;
    private final CurrentUserAdvice userAdvice;

    public TrustController(TrustService trustService, CurrentUserAdvice userAdvice) {
        this.trustService = trustService;
        this.userAdvice = userAdvice;
    }

    @GetMapping
    public String viewTrustPage(HttpSession session, Model model) {
        String me = userAdvice.resolveCurrentUser(session);
        model.addAttribute("view", trustService.buildView(me));
        model.addAttribute("currentUser", me);
        return "trust";
    }
}