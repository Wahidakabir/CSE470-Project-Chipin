package com.chipin.chipin.service;

import com.chipin.chipin.model.AppGroupMember;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

// Feature 2: finds the group and the real member list for the bills page.
@Service
public class BillWorkspaceService {

    private final GroupService groupService;
    private final List<String> demoMembers;

    public BillWorkspaceService(GroupService groupService,
                                @Value("${chipin.group.members:Afifa,Mufliha,Musarrat,Sayma}") List<String> demoMembers) {
        this.groupService = groupService;
        this.demoMembers = demoMembers;
    }

    public BillWorkspace resolve(String workspaceKey, String displayName) {
        return BillWorkspace.choose(workspaceKey, displayName, demoMembers, this::membersOfGroup);
    }

    private List<String> membersOfGroup(String workspaceKey) {
        return groupService.findByWorkspaceKey(workspaceKey)
                .map(group -> groupService.getMembers(group.getId()).stream()
                        .map(AppGroupMember::getMemberDisplayName)
                        .toList())
                .orElse(List.of());
    }
}
