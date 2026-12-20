package com.chipin.chipin.controller;

import com.chipin.chipin.dto.DashboardSummary;
import com.chipin.chipin.service.BillWorkspace;
import com.chipin.chipin.service.BillWorkspaceService;
import com.chipin.chipin.service.DashboardService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.time.LocalDate;

// Adds the small "to settle" summary shown in the sidebar of every page, for the signed-in member's
// own group. It is only worked out for normal page loads (a browser asking for HTML), never for the
// background requests that fetch JSON, and it never stops a page from loading.
@ControllerAdvice
public class SidebarSummaryAdvice {

    private final DashboardService dashboardService;
    private final BillWorkspaceService workspaces;
    private final CurrentUserAdvice userAdvice;

    public SidebarSummaryAdvice(DashboardService dashboardService,
                                BillWorkspaceService workspaces,
                                CurrentUserAdvice userAdvice) {
        this.dashboardService = dashboardService;
        this.workspaces = workspaces;
        this.userAdvice = userAdvice;
    }

    @ModelAttribute("sidebarSummary")
    public DashboardSummary sidebarSummary(HttpServletRequest request, HttpSession session) {
        if (!wantsHtmlPage(request) || !userAdvice.isAuthenticated(session)) {
            return null;
        }
        try {
            BillWorkspace ws = workspaces.resolve(userAdvice.resolveGroupId(session),
                    userAdvice.resolveCurrentUser(session));
            return dashboardService.getSummary(ws.groupId(), ws.members(), LocalDate.now());
        } catch (RuntimeException e) {
            return null;
        }
    }

    // A browser opening a page sends "Accept: text/html"; background JSON requests do not.
    public static boolean wantsHtmlPage(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String accept = request.getHeader("Accept");
        return accept != null && accept.contains("text/html");
    }
}
