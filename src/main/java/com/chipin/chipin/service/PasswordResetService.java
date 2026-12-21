package com.chipin.chipin.service;

import com.chipin.chipin.repository.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

// Sends and checks the codes for "Forgot password".
// Codes are kept in memory, so restarting the app cancels them.
@Service
public class PasswordResetService {

    static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    static final Duration RESEND_WAIT = Duration.ofMinutes(1);
    static final int MAX_ATTEMPTS = 5;
    static final int MAX_CODES_PER_HOUR = 5;

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private static final class Ticket {
        String code;
        Instant sentAt;
        Instant windowStart;
        int codesInWindow;
        int attempts;
    }

    private final AppUserRepository users;
    private final AuthService authService;
    private final JavaMailSender mailSender;
    private final String from;
    private final Clock clock;
    private final Executor mailExecutor;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Ticket> tickets = new ConcurrentHashMap<>();

    @Autowired
    public PasswordResetService(AppUserRepository users, AuthService authService, JavaMailSender mailSender,
                                @Value("${spring.mail.username:}") String from) {
        // Email is sent in the background, so the page answers equally fast for unknown addresses.
        this(users, authService, mailSender, from, Clock.systemUTC(), CompletableFuture::runAsync);
    }

    PasswordResetService(AppUserRepository users, AuthService authService, JavaMailSender mailSender,
                         String from, Clock clock, Executor mailExecutor) {
        this.users = users;
        this.authService = authService;
        this.mailSender = mailSender;
        this.from = from;
        this.clock = clock;
        this.mailExecutor = mailExecutor;
    }

    // Says nothing to the caller about whether the account exists.
    public synchronized void requestCode(String gmail) {
        String email = clean(gmail);
        if (users.findByGmailIgnoreCase(email).isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        Ticket ticket = tickets.computeIfAbsent(email, key -> new Ticket());
        if (ticket.sentAt != null && now.isBefore(ticket.sentAt.plus(RESEND_WAIT))) {
            return;
        }
        if (ticket.windowStart == null || now.isAfter(ticket.windowStart.plus(Duration.ofHours(1)))) {
            ticket.windowStart = now;
            ticket.codesInWindow = 0;
        }
        if (ticket.codesInWindow >= MAX_CODES_PER_HOUR) {
            return;
        }
        ticket.code = String.format("%06d", random.nextInt(1_000_000));
        ticket.sentAt = now;
        ticket.codesInWindow++;
        ticket.attempts = 0;
        send(email, ticket.code);
    }

    public synchronized void resetPassword(String gmail, String code, String newPassword) {
        String problem = PasswordPolicy.message(newPassword);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        String email = clean(gmail);
        Ticket ticket = tickets.get(email);
        if (ticket == null || ticket.code == null
                || clock.instant().isAfter(ticket.sentAt.plus(CODE_LIFETIME))
                || ticket.attempts >= MAX_ATTEMPTS) {
            throw invalidCode();
        }
        ticket.attempts++;
        if (code == null || !ticket.code.equals(code.trim())) {
            throw invalidCode();
        }
        authService.changePassword(email, newPassword);
        ticket.code = null; // each code works only once
    }

    private void send(String email, String code) {
        SimpleMailMessage message = new SimpleMailMessage();
        if (!from.isBlank()) {
            message.setFrom(from);
        }
        message.setTo(email);
        message.setSubject("Your Chipin password reset code");
        message.setText("Your code is " + code + ". It expires in " + CODE_LIFETIME.toMinutes()
                + " minutes.\n\nIf you did not ask for this, you can ignore this email.");
        mailExecutor.execute(() -> {
            try {
                mailSender.send(message);
            } catch (Exception e) {
                log.error("Could not send the password reset email. Check MAIL_USERNAME and MAIL_PASSWORD.", e);
            }
        });
    }

    private static IllegalArgumentException invalidCode() {
        return new IllegalArgumentException("That code is wrong or has expired. Request a new one if needed.");
    }

    private static String clean(String gmail) {
        return gmail == null ? "" : gmail.trim().toLowerCase();
    }
}
