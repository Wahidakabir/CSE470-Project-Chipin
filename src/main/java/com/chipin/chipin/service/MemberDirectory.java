package com.chipin.chipin.service;

import com.chipin.chipin.model.AppGroupMember;
import com.chipin.chipin.repository.AppGroupMemberRepository;
import com.chipin.chipin.repository.AppGroupRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

// The real members of a workspace. A personal workspace has only its owner.
@Service
public class MemberDirectory {

    private final AppGroupRepository groups;
    private final AppGroupMemberRepository members;

    public MemberDirectory(AppGroupRepository groups, AppGroupMemberRepository members) {
        this.groups = groups;
        this.members = members;
    }

    @Transactional(readOnly = true)
    public List<String> membersOf(String workspaceKey, String owner) {
        if (workspaceKey == null || workspaceKey.startsWith("personal_")) {
            return List.of(owner);
        }
        return groups.findByWorkspaceKey(workspaceKey)
                .map(g -> members.findByGroupIdOrderByIdAsc(g.getId()).stream()
                        .map(AppGroupMember::getMemberDisplayName)
                        .toList())
                .orElseGet(() -> List.of(owner));
    }

    // The security check: only members can act in a workspace.
    @Transactional(readOnly = true)
    public boolean isMember(String workspaceKey, String displayName, String owner) {
        return membersOf(workspaceKey, owner).stream().anyMatch(m -> m.equalsIgnoreCase(displayName));
    }
}