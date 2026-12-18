package com.chipin.chipin.controller;

import com.chipin.chipin.model.AppGroup;
import com.chipin.chipin.model.AppGroupMember;
import com.chipin.chipin.service.DashboardService;
import com.chipin.chipin.service.DebtReminderService;
import com.chipin.chipin.service.GroupService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

@Controller
public class DashboardController {

    private static final String DEFAULT_GROUP_ID = "group_01";
    private static final List<String> DEMO_MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final DashboardService dashboardService;
    private final GroupService groupService;
    private final CurrentUserAdvice userAdvice;
    private final DebtReminderService debtReminderService;

    @Autowired
    public DashboardController(DashboardService dashboardService,
                               GroupService groupService,
                               CurrentUserAdvice userAdvice,
                               @Autowired(required = false) DebtReminderService debtReminderService) {
        this.dashboardService = dashboardService;
        this.groupService = groupService;
        this.userAdvice = userAdvice;
        this.debtReminderService = debtReminderService;
    }

    @GetMapping("/dashboard")
    public String viewDashboard(HttpSession session, Model model) {
        String activeUser = userAdvice != null ? userAdvice.resolveCurrentUser(session) : "Guest";
        String uname = userAdvice != null ? userAdvice.resolveUsername(session) : null;
        String activeWorkspaceKey = userAdvice != null ? userAdvice.resolveGroupId(session) : "personal_guest";

        List<AppGroup> userGroups = Collections.emptyList();
        AppGroup activeGroup = null;
        List<AppGroupMember> activeGroupMembers = Collections.emptyList();

        if (groupService != null) {
            try {
                userGroups = groupService.getGroupsForUser(uname);
                activeGroup = groupService.findByWorkspaceKey(activeWorkspaceKey).orElse(null);
                if (activeGroup != null && activeGroup.getId() != null) {
                    activeGroupMembers = groupService.getMembers(activeGroup.getId());
                }
            } catch (Exception ignored) {
                userGroups = Collections.emptyList();
                activeGroup = null;
                activeGroupMembers = Collections.emptyList();
            }
        }

        model.addAttribute("sections", dashboardService.getSections());
        model.addAttribute("featureCount", dashboardService.getFeatureCount());
        model.addAttribute("summary", dashboardService.getSummary(DEFAULT_GROUP_ID, DEMO_MEMBERS, LocalDate.now()));
        if (debtReminderService != null) {
            try {
                model.addAttribute("overdueDashboard",
                        debtReminderService.getOverdueDashboard(DEFAULT_GROUP_ID, activeUser, LocalDate.now()));
            } catch (Exception ignored) {
            }
        }
        model.addAttribute("currentUser", activeUser);
        model.addAttribute("members", DEMO_MEMBERS);
        model.addAttribute("userGroups", userGroups);
        model.addAttribute("activeGroup", activeGroup);
        model.addAttribute("activeGroupMembers", activeGroupMembers);
        model.addAttribute("personalWorkspaceKey", uname != null ? "personal_" + uname.toLowerCase() : "personal_guest");
        return "dashboard";
    }
}