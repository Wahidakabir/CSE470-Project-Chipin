package com.chipin.chipin.controller;

import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice
public class CurrentUserAdvice {

    public static final String SESSION_DISPLAY_NAME = "CHIPIN_DISPLAY_NAME";
    public static final String SESSION_USERNAME = "CHIPIN_USERNAME";
    public static final String SESSION_GMAIL = "CHIPIN_GMAIL";
    public static final String SESSION_GROUP_ID = "CHIPIN_GROUP_ID";
    public static final String SESSION_GROUP_NAME = "CHIPIN_GROUP_NAME";

    @ModelAttribute("currentUser")
    public String resolveCurrentUser(HttpSession session) {
        Object sessionUser = session.getAttribute(SESSION_DISPLAY_NAME);
        if (sessionUser != null && !sessionUser.toString().isBlank()) {
            return sessionUser.toString();
        }
        return "Guest";
    }

    @ModelAttribute("loggedInUsername")
    public String resolveUsername(HttpSession session) {
        Object u = session.getAttribute(SESSION_USERNAME);
        return u != null ? u.toString() : null;
    }

    @ModelAttribute("loggedInGmail")
    public String resolveGmail(HttpSession session) {
        Object g = session.getAttribute(SESSION_GMAIL);
        return g != null ? g.toString() : null;
    }

    @ModelAttribute("loggedInGroupId")
    public String resolveGroupId(HttpSession session) {
        Object grp = session.getAttribute(SESSION_GROUP_ID);
        if (grp != null && !grp.toString().isBlank()) {
            return grp.toString();
        }
        Object uname = session.getAttribute(SESSION_USERNAME);
        return uname != null ? "personal_" + uname.toString().toLowerCase() : "personal_guest";
    }

    @ModelAttribute("isGroupWorkspace")
    public boolean isGroupWorkspace(HttpSession session) {
        Object gName = session.getAttribute(SESSION_GROUP_NAME);
        Object grp = session.getAttribute(SESSION_GROUP_ID);
        return gName != null && !gName.toString().isBlank()
                && grp != null && grp.toString().startsWith("grp_");
    }

    @ModelAttribute("activeWorkspaceLabel")
    public String resolveWorkspaceLabel(HttpSession session) {
        if (isGroupWorkspace(session)) {
            return "Group: " + session.getAttribute(SESSION_GROUP_NAME).toString();
        }
        return "Personal Account (" + resolveCurrentUser(session) + ")";
    }

    @ModelAttribute("isAuthenticated")
    public boolean isAuthenticated(HttpSession session) {
        return session.getAttribute(SESSION_USERNAME) != null;
    }
}