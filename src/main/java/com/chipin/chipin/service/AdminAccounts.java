package com.chipin.chipin.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// The admin logins. They are set on the server (never in the code) and are not normal user accounts.
@Service
public class AdminAccounts {

    // The names admins act under. No user may register with them.
    public static final String FIRST_ADMIN = "System Admin";
    public static final String SECOND_ADMIN = "System Admin 2";

    private static final int MAX_FAILURES = 5;
    private static final long LOCK_SECONDS = 15 * 60;

    private record Account(String username, String password, String actorName) {}

    private final List<Account> accounts = new ArrayList<>();
    private int failures;
    private Instant lockedUntil = Instant.MIN;

    public AdminAccounts(@Value("${chipin.admin.username:}") String username,
                         @Value("${chipin.admin.password:}") String password,
                         @Value("${chipin.admin2.username:}") String username2,
                         @Value("${chipin.admin2.password:}") String password2) {
        add(username, password, FIRST_ADMIN);
        add(username2, password2, SECOND_ADMIN);
    }

    private void add(String username, String password, String actorName) {
        // An account without a username and a reasonably long password stays switched off.
        if (username != null && !username.isBlank() && password != null && password.length() >= 8) {
            accounts.add(new Account(username.trim(), password, actorName));
        }
    }

    // Returns the admin's name when the login is correct.
    public synchronized Optional<String> login(String username, String password) {
        if (Instant.now().isBefore(lockedUntil)) {
            return Optional.empty();
        }
        for (Account account : accounts) {
            if (account.username().equalsIgnoreCase(username.trim()) && MessageDigest.isEqual(
                    account.password().getBytes(StandardCharsets.UTF_8),
                    password.getBytes(StandardCharsets.UTF_8))) {
                failures = 0;
                return Optional.of(account.actorName());
            }
        }
        if (++failures >= MAX_FAILURES) {
            failures = 0;
            lockedUntil = Instant.now().plusSeconds(LOCK_SECONDS);
        }
        return Optional.empty();
    }
}
