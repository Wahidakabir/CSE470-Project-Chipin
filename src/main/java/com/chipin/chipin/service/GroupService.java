package com.chipin.chipin.service;

import com.chipin.chipin.model.AppGroup;
import com.chipin.chipin.model.AppGroupMember;
import com.chipin.chipin.model.AppUser;
import com.chipin.chipin.repository.AppGroupMemberRepository;
import com.chipin.chipin.repository.AppGroupRepository;
import com.chipin.chipin.repository.AppUserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Service
public class GroupService {

    private final AppGroupRepository groupRepository;
    private final AppGroupMemberRepository memberRepository;
    private final AppUserRepository userRepository;

    public GroupService(AppGroupRepository groupRepository,
                        AppGroupMemberRepository memberRepository,
                        AppUserRepository userRepository) {
        this.groupRepository = groupRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<AppGroup> getGroupsForUser(String username) {
        if (username == null || username.isBlank()) {
            return Collections.emptyList();
        }
        List<Long> groupIds = memberRepository.findByMemberUsernameIgnoreCase(username).stream()
                .map(AppGroupMember::getGroupId)
                .distinct()
                .toList();
        if (groupIds.isEmpty()) {
            return Collections.emptyList();
        }
        return groupRepository.findByIdInOrderByIdDesc(groupIds);
    }

    @Transactional(readOnly = true)
    public List<AppGroupMember> getMembers(Long groupId) {
        return memberRepository.findByGroupIdOrderByIdAsc(groupId);
    }

    @Transactional(readOnly = true)
    public Optional<AppGroup> findByWorkspaceKey(String workspaceKey) {
        if (workspaceKey == null || workspaceKey.isBlank()) {
            return Optional.empty();
        }
        return groupRepository.findByWorkspaceKey(workspaceKey);
    }

    @Transactional
    public AppGroup createGroup(String groupName, AppUser creator) {
        if (creator == null) {
            throw new IllegalArgumentException("You must be signed in to create a group.");
        }
        String cleanName = groupName == null ? "" : groupName.trim();
        if (cleanName.isBlank()) {
            throw new IllegalArgumentException("Please enter a group name.");
        }
        String slug = cleanName.toLowerCase().replaceAll("[^a-z0-9]+", "_").replaceAll("^_|_$", "");
        if (slug.isBlank()) {
            slug = "team";
        }
        String key = "grp_" + creator.getUsername() + "_" + slug + "_" + (System.currentTimeMillis() % 10000);

        AppGroup group = new AppGroup();
        group.setName(cleanName);
        group.setOwnerUsername(creator.getUsername());
        group.setWorkspaceKey(key);
        AppGroup saved = groupRepository.save(group);

        AppGroupMember ownerMember = new AppGroupMember();
        ownerMember.setGroupId(saved.getId());
        ownerMember.setMemberUsername(creator.getUsername());
        ownerMember.setMemberDisplayName(creator.getDisplayName());
        ownerMember.setMemberGmail(creator.getGmail());
        memberRepository.save(ownerMember);

        return saved;
    }

    @Transactional
    public AppGroupMember addMemberToGroup(Long groupId, String gmailOrUsername, String requesterUsername) {
        AppGroup group = groupRepository.findById(groupId)
                .orElseThrow(() -> new IllegalArgumentException("Group not found."));
        if (!memberRepository.existsByGroupIdAndMemberUsernameIgnoreCase(groupId, requesterUsername)) {
            throw new IllegalArgumentException("Only members of this group can add new members.");
        }
        String lookup = gmailOrUsername == null ? "" : gmailOrUsername.trim();
        if (lookup.isBlank()) {
            throw new IllegalArgumentException("Enter a member's Gmail or username.");
        }

        AppUser target = userRepository.findByGmailIgnoreCase(lookup)
                .or(() -> userRepository.findByUsernameIgnoreCase(lookup))
                .or(() -> userRepository.findByDisplayNameIgnoreCase(lookup))
                .orElseThrow(() -> new IllegalArgumentException("No registered user found with '" + lookup + "'. Ask them to sign up first."));

        if (memberRepository.existsByGroupIdAndMemberUsernameIgnoreCase(groupId, target.getUsername())) {
            throw new IllegalArgumentException(target.getDisplayName() + " is already in '" + group.getName() + "'.");
        }

        AppGroupMember m = new AppGroupMember();
        m.setGroupId(group.getId());
        m.setMemberUsername(target.getUsername());
        m.setMemberDisplayName(target.getDisplayName());
        m.setMemberGmail(target.getGmail());
        return memberRepository.save(m);
    }
}