package com.chipin.chipin.service;

import com.chipin.chipin.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import com.chipin.chipin.model.AccountStatus;
import com.chipin.chipin.model.AnomalyFlag;
import com.chipin.chipin.model.AnomalyStatus;
import com.chipin.chipin.model.BanRequest;
import com.chipin.chipin.model.BanRequestStatus;
import com.chipin.chipin.model.UserStatusHistory;
import com.chipin.chipin.repository.AnomalyFlagRepository;
import com.chipin.chipin.repository.BanRequestRepository;
import com.chipin.chipin.repository.UserStatusHistoryRepository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Feature 18, part 2: holds, suspension, reinstatement and the two-step ban.
 * Every status change is a new history row. Nothing is updated or deleted.
 */
@Service
public class AccountStatusService {

    private final UserStatusHistoryRepository history;
    private final BanRequestRepository bans;
    private final AnomalyFlagRepository flags;
    private final VerificationAuthorizationService auth;
    private final Set<String> members;
    // Optional, so tests that build the service by hand still work. Spring fills it in.
    @Autowired(required = false)
    private AppUserRepository appUsers;

    public AccountStatusService(UserStatusHistoryRepository history, BanRequestRepository bans,
                                AnomalyFlagRepository flags, VerificationAuthorizationService auth,
                                @Value("${chipin.group.members:Afifa,Mufliha,Musarrat,Sayma}") List<String> members) {
        this.history = history;
        this.bans = bans;
        this.flags = flags;
        this.auth = auth;
        this.members = new HashSet<>(members);
    }

    // ---------- Reading ----------

    @Transactional(readOnly = true)
    public AccountStatus currentStatus(String userId) {
        return history.findByUserIdOrderByIdDesc(userId).stream().findFirst()
                .map(UserStatusHistory::getStatus)
                .orElse(AccountStatus.ACTIVE);
    }

    // Shows PENDING_BAN_APPROVAL while a suspended member has a ban waiting for a second member.
    @Transactional(readOnly = true)
    public String displayStatus(String userId) {
        AccountStatus status = currentStatus(userId);
        if (status == AccountStatus.SUSPENDED
                && !bans.findByUserIdAndStatus(userId, BanRequestStatus.PENDING).isEmpty()) {
            return "PENDING_BAN_APPROVAL";
        }
        return status.name();
    }

    @Transactional(readOnly = true)
    public Map<String, String> statusTable(List<String> memberIds) {
        Map<String, String> table = new TreeMap<>();
        for (String m : memberIds) {
            table.put(m, displayStatus(m));
        }
        return table;
    }

    @Transactional(readOnly = true)
    public List<BanRequest> pendingBanRequests() {
        return bans.findByStatus(BanRequestStatus.PENDING);
    }

    // The hold. Quiz sessions and, later, conversions and overdraft draws call this first.
    // A member is blocked while suspended or banned, and while any of their flags is still open.
    @Transactional(readOnly = true)
    public void requireCanUseFeatures(String userId) {
        AccountStatus status = currentStatus(userId);
        if (status == AccountStatus.BANNED) {
            throw new IllegalStateException("This account is banned.");
        }
        if (status == AccountStatus.SUSPENDED) {
            throw new IllegalStateException("This account is suspended while an admin reviews it.");
        }
        boolean underReview = flags.findByStatus(AnomalyStatus.OPEN).stream()
                .anyMatch(f -> userId.equals(f.getSubjectUserId()));
        if (underReview) {
            throw new IllegalStateException("Your account is on hold while a flag is under review.");
        }
    }

    // ---------- Writing ----------

    @Transactional
    public void suspend(String adminId, String userId, String reason) {
        auth.checkAdmin(adminId);
        String member = requireMember(userId);
        String why = requireText(reason, "Give a reason for the suspension.");
        AccountStatus now = currentStatus(member);
        if (now == AccountStatus.BANNED) {
            throw new IllegalStateException("A banned account cannot be suspended.");
        }
        if (now == AccountStatus.SUSPENDED) {
            throw new IllegalStateException("This account is already suspended.");
        }
        record(member, AccountStatus.SUSPENDED, why, adminId.trim());
    }

    @Transactional
    public void reinstate(String adminId, String userId, String note) {
        auth.checkAdmin(adminId);
        String member = requireMember(userId);
        String why = requireText(note, "Give a note for the reinstatement.");
        if (currentStatus(member) != AccountStatus.SUSPENDED) {
            throw new IllegalStateException("Only a suspended account can be reinstated.");
        }
        record(member, AccountStatus.ACTIVE, why, adminId.trim());
    }

    // Step 1 of a ban. Needs a confirmed flag against this member, and the member must already be suspended.
    @Transactional
    public BanRequest requestBan(String adminId, String userId, Long flagId, String reason) {
        auth.checkAdmin(adminId);
        String member = requireMember(userId);
        String why = requireText(reason, "Give a written reason for the ban.");
        if (currentStatus(member) != AccountStatus.SUSPENDED) {
            throw new IllegalStateException("Suspend the account first. A ban is requested only for a suspended account.");
        }
        if (!bans.findByUserIdAndStatus(member, BanRequestStatus.PENDING).isEmpty()) {
            throw new IllegalStateException("A ban request is already waiting for a second member.");
        }
        if (flagId == null) {
            throw new IllegalArgumentException("A ban must be linked to a confirmed flag.");
        }
        AnomalyFlag flag = flags.findById(flagId)
                .orElseThrow(() -> new IllegalArgumentException("Flag not found: #" + flagId));
        if (flag.getStatus() != AnomalyStatus.CONFIRMED || !member.equals(flag.getSubjectUserId())) {
            throw new IllegalArgumentException("A ban must be linked to a confirmed flag against this member.");
        }

        BanRequest request = new BanRequest();
        request.setUserId(member);
        request.setRequestedBy(adminId.trim());
        request.setReason(why);
        request.setLinkedFlagId(flagId);
        request.setStatus(BanRequestStatus.PENDING);
        request.setCreatedAt(LocalDateTime.now());
        return bans.save(request);
    }

    // Step 2 of a ban. Any group member except the requester and the member themselves can approve it.
    @Transactional
    public BanRequest approveBan(String approverId, Long requestId, String note) {
        // A second admin may approve too; the requester still cannot.
        String approver = auth.isAdmin(approverId) ? approverId.trim() : requireMember(approverId);
        String why = requireText(note, "Give a note for the approval.");
        BanRequest request = bans.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Ban request not found: #" + requestId));
        if (request.getStatus() != BanRequestStatus.PENDING) {
            throw new IllegalStateException("This ban request is no longer pending.");
        }
        if (approver.equalsIgnoreCase(request.getRequestedBy())) {
            throw new SecurityException("The person who requested a ban cannot approve it.");
        }
        if (approver.equalsIgnoreCase(request.getUserId())) {
            throw new SecurityException("A member cannot approve a ban against themselves.");
        }

        request.setStatus(BanRequestStatus.APPROVED);
        request.setApprovedBy(approver);
        request.setDecidedAt(LocalDateTime.now());
        bans.save(request);
        record(request.getUserId(), AccountStatus.BANNED,
                "Ban approved by " + approver + ": " + why + " (requested by " + request.getRequestedBy() + ").",
                approver);
        return request;
    }

    // A short line that every page can show, so members see a suspension is in place.
    @Transactional(readOnly = true)
    public String bannerFor(String userId) {
        AccountStatus status = currentStatus(userId);
        if (status == AccountStatus.ACTIVE) {
            return null;
        }
        String latest = history.findByUserIdOrderByIdDesc(userId).get(0).getReason();
        return userId + " is " + status.name().toLowerCase() + ". Reason: " + latest;
    }

    // ---------- Helpers ----------

    private void record(String userId, AccountStatus status, String reason, String changedBy) {
        UserStatusHistory row = new UserStatusHistory();
        row.setUserId(userId);
        row.setStatus(status);
        row.setReason(reason);
        row.setChangedBy(changedBy);
        row.setChangedAt(LocalDateTime.now());
        history.save(row);
    }

    private String requireMember(String userId) {
        String clean = requireText(userId, "Choose a member.");
        boolean known = members.contains(clean)
                || (appUsers != null && appUsers.existsByDisplayNameIgnoreCase(clean));
        if (!known) {
            throw new IllegalArgumentException("Unknown member: " + clean);
        }
        return clean;
    
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        if (value.trim().length() > 255) {
            throw new IllegalArgumentException("Text cannot exceed 255 characters.");
        }
        return value.trim();
    }
}