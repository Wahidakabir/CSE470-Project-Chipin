package com.chipin.chipin.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "app_group_members")
public class AppGroupMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "group_id", nullable = false)
    private Long groupId;

    @Column(name = "member_username", nullable = false, length = 80)
    private String memberUsername;

    @Column(name = "member_display_name", nullable = false, length = 100)
    private String memberDisplayName;

    @Column(name = "member_gmail", nullable = false, length = 140)
    private String memberGmail;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private LocalDateTime joinedAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getGroupId() { return groupId; }
    public void setGroupId(Long groupId) { this.groupId = groupId; }
    public String getMemberUsername() { return memberUsername; }
    public void setMemberUsername(String memberUsername) { this.memberUsername = memberUsername; }
    public String getMemberDisplayName() { return memberDisplayName; }
    public void setMemberDisplayName(String memberDisplayName) { this.memberDisplayName = memberDisplayName; }
    public String getMemberGmail() { return memberGmail; }
    public void setMemberGmail(String memberGmail) { this.memberGmail = memberGmail; }
    public LocalDateTime getJoinedAt() { return joinedAt; }
}