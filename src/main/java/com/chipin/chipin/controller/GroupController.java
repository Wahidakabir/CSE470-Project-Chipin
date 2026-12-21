package com.chipin.chipin.controller;

import com.chipin.chipin.model.AppGroup;
import com.chipin.chipin.model.AppUser;
import com.chipin.chipin.repository.AppUserRepository;
import com.chipin.chipin.service.GroupService;
import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/groups")
public class GroupController {

    private final GroupService groupService;
    private final AppUserRepository userRepository;

    public GroupController(GroupService groupService, AppUserRepository userRepository) {
        this.groupService = groupService;
        this.userRepository = userRepository;
    }

    @PostMapping("/create")
    public String createGroup(@RequestParam String groupName,
                              HttpSession session,
                              RedirectAttributes ra) {
        try {
            Object unameObj = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
            if (unameObj == null) {
                return "redirect:/login";
            }
            AppUser user = userRepository.findByUsernameIgnoreCase(unameObj.toString())
                    .orElseThrow(() -> new IllegalArgumentException("User account not found."));
            AppGroup created = groupService.createGroup(groupName, user);
            session.setAttribute(CurrentUserAdvice.SESSION_GROUP_ID, created.getWorkspaceKey());
            session.setAttribute(CurrentUserAdvice.SESSION_GROUP_NAME, created.getName());
            ra.addFlashAttribute("successMessage", "Created group '" + created.getName() + "'. You can now add members!");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/dashboard";
    }

    @PostMapping("/add-member")
    public String addMember(@RequestParam Long groupId,
                            @RequestParam String memberGmailOrUsername,
                            HttpSession session,
                            RedirectAttributes ra) {
        try {
            Object unameObj = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
            if (unameObj == null) {
                return "redirect:/login";
            }
            var added = groupService.addMemberToGroup(groupId, memberGmailOrUsername, unameObj.toString());
            ra.addFlashAttribute("successMessage", "Added " + added.getMemberDisplayName() + " (" + added.getMemberGmail() + ") to the group.");
        } catch (Exception e) {
            ra.addFlashAttribute("errorMessage", e.getMessage());
        }
        return "redirect:/dashboard";
    }

    @PostMapping("/switch")
    public String switchWorkspace(@RequestParam String targetWorkspaceKey,
                                  HttpSession session,
                                  RedirectAttributes ra) {
        Object unameObj = session.getAttribute(CurrentUserAdvice.SESSION_USERNAME);
        if (unameObj == null) {
            return "redirect:/login";
        }
        String uname = unameObj.toString().toLowerCase();
        String personalKey = "personal_" + uname;
        if (personalKey.equals(targetWorkspaceKey)) {
            session.setAttribute(CurrentUserAdvice.SESSION_GROUP_ID, personalKey);
            session.removeAttribute(CurrentUserAdvice.SESSION_GROUP_NAME);
            ra.addFlashAttribute("successMessage", "Switched to your exclusive Personal Account.");
        } else {
            groupService.getGroupsForUser(uname).stream()
                    .filter(g -> g.getWorkspaceKey().equals(targetWorkspaceKey))
                    .findFirst()
                    .ifPresent(grp -> {
                session.setAttribute(CurrentUserAdvice.SESSION_GROUP_ID, grp.getWorkspaceKey());
                session.setAttribute(CurrentUserAdvice.SESSION_GROUP_NAME, grp.getName());
                ra.addFlashAttribute("successMessage", "Switched to group '" + grp.getName() + "'.");
            });
        }
        return "redirect:/dashboard";
    }
}