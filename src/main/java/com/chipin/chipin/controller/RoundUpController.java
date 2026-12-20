package com.chipin.chipin.controller;

import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.RoundUpService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

// Feature 3: Round-Up with Boosters
// The signed-in member and group come from the login session, never from the URL or a fixed list.
@Controller
@RequestMapping("/roundup")
public class RoundUpController {

    private final RoundUpService roundUpService;

    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public RoundUpController(RoundUpService roundUpService,
                             BillWorkspaceService workspaces,
                             CurrentUserAdvice userAdvice) {
        this.roundUpService = roundUpService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    private BillWorkspace workspace(HttpSession session) {
        return workspaces.resolve(userAdvice.resolveGroupId(session), userAdvice.resolveCurrentUser(session));
    }

    @GetMapping
    public String viewRoundUpPage(HttpSession session, Model model) {
        BillWorkspace ws = workspace(session);
        model.addAttribute("overview",
                roundUpService.getOverview(ws.groupId(), userAdvice.resolveCurrentUser(session)));
        model.addAttribute("members", ws.members());
        return "roundup";
    }

    // Unticked checkboxes are not sent by the browser, so they default to false.
    @PostMapping("/settings")
    public String saveSettings(@RequestParam(defaultValue = "false") boolean enabled,
                               @RequestParam BigDecimal roundTo,
                               @RequestParam(defaultValue = "false") boolean weekendDoubleEnabled,
                               @RequestParam(defaultValue = "false") boolean fixedExtraEnabled,
                               @RequestParam(required = false) BigDecimal fixedExtraAmount,
                               @RequestParam String destinationType,
                               @RequestParam String destinationName,
                               HttpSession session,
                               RedirectAttributes redirectAttributes) {
        try {
            roundUpService.saveSettings(workspace(session).groupId(), userAdvice.resolveCurrentUser(session), enabled, roundTo,
                    weekendDoubleEnabled, fixedExtraEnabled, fixedExtraAmount,
                    destinationType, destinationName);
            redirectAttributes.addFlashAttribute("successMessage", "Round-up rules saved.");
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/roundup";
    }
}
