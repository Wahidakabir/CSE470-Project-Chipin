package com.chipin.chipin.controller;

import com.chipin.chipin.service.MemberDirectory;
import com.chipin.chipin.service.TrustService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.util.List;

// Feature 17: read-only page. A member sees their own history and the real group's scores.
@Controller
@RequestMapping("/trust")
public class TrustController {

    private final TrustService trustService;
    private final CurrentUserAdvice userAdvice;
    private final MemberDirectory directory;

    public TrustController(TrustService trustService, CurrentUserAdvice userAdvice, MemberDirectory directory) {
        this.trustService = trustService;
        this.userAdvice = userAdvice;
        this.directory = directory;
    }

    @GetMapping
    public String viewTrustPage(HttpSession session, Model model) {
        String me = userAdvice.resolveCurrentUser(session);
        List<String> members = directory.membersOf(userAdvice.resolveGroupId(session), me);
        model.addAttribute("view", trustService.buildView(me, members));
        model.addAttribute("currentUser", me);
        return "trust";
    }
}