package com.chipin.chipin.service;

import com.chipin.chipin.model.PaymentVerification;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service managing administrator role resolution and access control for Feature 12.
 * Adheres to project's demo-user convention while providing strict service-layer checks.
 */
@Service
public class VerificationAuthorizationService {

    private final Set<String> adminUsers;

    public VerificationAuthorizationService(@Value("${chipin.group.admin-users:System Admin,System Admin 2}") String adminUsersConfig) {
        if (adminUsersConfig != null && !adminUsersConfig.isBlank()) {
            this.adminUsers = Arrays.stream(adminUsersConfig.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toSet());
        } else {
            this.adminUsers = Set.of(AdminAccounts.FIRST_ADMIN, AdminAccounts.SECOND_ADMIN);
        }
    }

    /**
     * Checks whether a given user is in the configured group administrators set.
     */
    public boolean isAdmin(String userId) {
        if (userId == null || userId.isBlank()) {
            return false;
        }
        String cleanUser = userId.trim();
        return adminUsers.stream().anyMatch(admin -> admin.equalsIgnoreCase(cleanUser));
    }

    /**
     * Enforces that the user has administrator authorization.
     * Throws SecurityException if unauthorized.
     */
    public void checkAdmin(String userId) {
        if (!isAdmin(userId)) {
            throw new SecurityException("Access denied: User '" + userId + "' is not an authorized administrator.");
        }
    }

    /**
     * Enforces that the requesting user is either the debtor, the creditor, or an administrator.
     * Prevents third-party members from accessing payment evidence.
     */
    public void checkEvidenceAccess(PaymentVerification verification, String requestingUserId) {
        if (requestingUserId == null || requestingUserId.isBlank()) {
            throw new SecurityException("Access denied: Anonymous users cannot access payment evidence.");
        }
        String user = requestingUserId.trim();
        boolean isDebtor = user.equalsIgnoreCase(verification.getFromUserId());
        boolean isCreditor = user.equalsIgnoreCase(verification.getToUserId());
        boolean isAdministrator = isAdmin(user);

        if (!isDebtor && !isCreditor && !isAdministrator) {
            throw new SecurityException("Access denied: You are not authorized to view this payment evidence.");
        }
    }
}
