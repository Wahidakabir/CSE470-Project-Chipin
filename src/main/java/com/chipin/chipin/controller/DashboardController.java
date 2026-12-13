package com.chipin.chipin.controller;

import com.chipin.chipin.service.DashboardService;
import com.chipin.chipin.service.DebtReminderService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.List;

// Dashboard page: links to every feature plus a few live numbers.
@Controller
public class DashboardController {

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final DashboardService dashboardService;
    private final DebtReminderService debtReminderService;

    public DashboardController(DashboardService dashboardService) {
        this(dashboardService, null);
    }

    @Autowired
    public DashboardController(DashboardService dashboardService,
                               @Autowired(required = false) DebtReminderService debtReminderService) {
        this.dashboardService = dashboardService;
        this.debtReminderService = debtReminderService;
    }

    // The app opens on the dashboard.
    @GetMapping("/")
    public String home() {
        return "redirect:/dashboard";
    }

    @GetMapping("/dashboard")
    public String viewDashboard(@RequestParam(defaultValue = "Mufliha") String currentUser, Model model) {
        model.addAttribute("sections", dashboardService.getSections());
        model.addAttribute("featureCount", dashboardService.getFeatureCount());
        model.addAttribute("summary", dashboardService.getSummary(DEFAULT_GROUP_ID, DEMO_MEMBERS, LocalDate.now()));
        if (debtReminderService != null) {
            model.addAttribute("overdueDashboard",
                    debtReminderService.getOverdueDashboard(DEFAULT_GROUP_ID, currentUser, LocalDate.now()));
        }
        model.addAttribute("currentUser", currentUser);
        model.addAttribute("members", DEMO_MEMBERS);
        return "dashboard";
    }
}
