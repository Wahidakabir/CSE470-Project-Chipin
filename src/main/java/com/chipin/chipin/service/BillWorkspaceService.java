package com.chipin.chipin.service;

import com.chipin.chipin.model.AppGroupMember;
import org.springframework.stereotype.Service;

import java.util.List;

// Feature 2: finds the group and the real member list for the bills page.
@Service
public class BillWorkspaceService {

    private final GroupService groupService;

    public BillWorkspaceService(GroupService groupService) {
        this.groupService = groupService;
    }

    public BillWorkspace resolve(String workspaceKey, String displayName) {
        return BillWorkspace.choose(workspaceKey, displayName, this::membersOfGroup);
    }

    private List<String> membersOfGroup(String workspaceKey) {
        return groupService.findByWorkspaceKey(workspaceKey)
                .map(group -> groupService.getMembers(group.getId()).stream()
                        .map(AppGroupMember::getMemberDisplayName)
                        .toList())
                .orElse(List.of());
    }
}
