package com.chipin.chipin.controller;

import com.chipin.chipin.service.TrustService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Arrays;
import java.util.List;

// Feature 17: read-only history page. The controller only passes data to the view.
@Controller
@RequestMapping("/trust")
public class TrustController {

    private static final List<String> DEMO_MEMBERS = Arrays.asList("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final TrustService trustService;

    public TrustController(TrustService trustService) {
        this.trustService = trustService;
    }

    @GetMapping
    public String viewTrustPage(@RequestParam(defaultValue = "Mufliha") String currentUser, Model model) {
        model.addAttribute("view", trustService.buildView(currentUser));
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        return "trust";
    }
}