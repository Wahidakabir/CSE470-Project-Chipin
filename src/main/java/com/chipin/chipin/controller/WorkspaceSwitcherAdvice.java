package com.chipin.chipin.controller;

import com.chipin.chipin.model.AppGroup;
import com.chipin.chipin.service.GroupService;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

// Gives every page what the sidebar needs to show the Personal / Group menu.
@ControllerAdvice
public class WorkspaceSwitcherAdvice {

    private final GroupService groupService;

    public WorkspaceSwitcherAdvice(GroupService groupService) {
        this.groupService = groupService;
    }

    @ModelAttribute("personalWorkspaceKey")
    public String personalWorkspaceKey(HttpSession session) {
        Object username = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
        return username == null ? null : "personal_" + username.toString().toLowerCase();
    }

    @ModelAttribute("userGroups")
    public List<AppGroup> userGroups(HttpSession session) {
        Object username = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
        return username == null ? List.of() : groupService.getGroupsForUser(username.toString());
    }
}
