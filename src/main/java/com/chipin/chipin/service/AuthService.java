package com.chipin.chipin.service;

import com.chipin.chipin.model.AppUser;
import com.chipin.chipin.repository.AppUserRepository;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

@Service
public class AuthService {

    private static final List<String> DEFAULT_MEMBERS = List.of("Afifa", "Mufliha", "Musarrat", "Sayma");

    private final AppUserRepository userRepository;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @PostConstruct
    @Transactional
    public void seedDefaultUsers() {
        for (String name : DEFAULT_MEMBERS) {
            String lower = name.toLowerCase();
            String email = lower + "@gmail.com";
            if (!userRepository.existsByGmailIgnoreCase(email) && !userRepository.existsByUsernameIgnoreCase(lower)) {
                AppUser user = new AppUser();
                user.setGmail(email);
                user.setUsername(lower);
                user.setDisplayName(name);
                user.setRole("MEMBER");
                user.setGroupId("personal_" + lower);
                user.setPasswordHash(hashPassword("chipin123"));
                userRepository.save(user);
            }
        }
    }

    @Transactional
    public AppUser registerWithGmail(String gmail, String password, String displayName, String groupName) {
        String cleanGmail = gmail == null ? "" : gmail.trim().toLowerCase();
        if (cleanGmail.isBlank() || !cleanGmail.contains("@")) {
            throw new IllegalArgumentException("Please enter a valid Gmail address.");
        }
        String passwordProblem = PasswordPolicy.message(password);
        if (passwordProblem != null) {
            throw new IllegalArgumentException(passwordProblem);
        }
        if (userRepository.existsByGmailIgnoreCase(cleanGmail)) {
            throw new IllegalArgumentException("An account with '" + cleanGmail + "' already exists.");
        }

        String prefix = cleanGmail.substring(0, cleanGmail.indexOf('@')).replaceAll("[^a-z0-9._-]", "");
        if (prefix.isBlank()) {
            prefix = "user";
        }
        String baseUsername = prefix;
        String candidateUsername = baseUsername;
        int suffix = 1;
        while (userRepository.existsByUsernameIgnoreCase(candidateUsername)) {
            candidateUsername = baseUsername + suffix++;
        }

        String cleanDisplay = (displayName == null || displayName.isBlank())
                ? Character.toUpperCase(prefix.charAt(0)) + prefix.substring(1)
                : displayName.trim();
        if (cleanDisplay.equalsIgnoreCase(AdminAccounts.FIRST_ADMIN)
                || cleanDisplay.equalsIgnoreCase(AdminAccounts.SECOND_ADMIN)
                || userRepository.existsByDisplayNameIgnoreCase(cleanDisplay)) {
            throw new IllegalArgumentException("The name '" + cleanDisplay + "' is already taken. Choose another name.");
        }
        AppUser user = new AppUser();
        user.setGmail(cleanGmail);
        user.setUsername(candidateUsername);
        user.setDisplayName(cleanDisplay);
        user.setRole("MEMBER");
        user.setGroupId("personal_" + candidateUsername);
        user.setPasswordHash(hashPassword(password));
        return userRepository.save(user);
    }

    @Transactional(readOnly = true)
    public Optional<AppUser> authenticate(String gmailOrName, String rawPassword) {
        if (gmailOrName == null || gmailOrName.isBlank() || rawPassword == null) {
            return Optional.empty();
        }
        String lookup = gmailOrName.trim();
        Optional<AppUser> found = userRepository.findByGmailIgnoreCase(lookup)
                .or(() -> userRepository.findByUsernameIgnoreCase(lookup))
                .or(() -> userRepository.findByDisplayNameIgnoreCase(lookup));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AppUser user = found.get();
        return verifyPassword(rawPassword, user.getPasswordHash()) ? Optional.of(user) : Optional.empty();
    }

    // Used by "Forgot password", after the emailed code has been checked.
    @Transactional
    public void changePassword(String gmail, String newPassword) {
        String problem = PasswordPolicy.message(newPassword);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        AppUser user = userRepository.findByGmailIgnoreCase(gmail)
                .orElseThrow(() -> new IllegalArgumentException("Account not found."));
        user.setPasswordHash(hashPassword(newPassword));
        userRepository.save(user);
    }

    private String hashPassword(String rawPassword) {
        byte[] salt = new byte[16];
        secureRandom.nextBytes(salt);
        byte[] digest = sha256WithSalt(rawPassword, salt);
        return Base64.getEncoder().encodeToString(salt) + ":" + Base64.getEncoder().encodeToString(digest);
    }

    private boolean verifyPassword(String rawPassword, String storedHash) {
        if (storedHash == null || storedHash.isBlank() || !storedHash.contains(":")) {
            return false;
        }
        String[] parts = storedHash.split(":", 2);
        byte[] salt = Base64.getDecoder().decode(parts[0]);
        byte[] expected = Base64.getDecoder().decode(parts[1]);
        byte[] actual = sha256WithSalt(rawPassword, salt);
        return MessageDigest.isEqual(expected, actual);
    }

    private byte[] sha256WithSalt(String rawPassword, byte[] salt) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            return md.digest(rawPassword.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("Password hashing failed", e);
        }
    }
}