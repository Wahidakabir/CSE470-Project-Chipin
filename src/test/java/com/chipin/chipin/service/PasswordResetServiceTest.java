package com.chipin.chipin.service;

import com.chipin.chipin.model.AppUser;
import com.chipin.chipin.repository.AppUserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {

    private static final String EMAIL = "sam@example.com";
    private static final String NEW_PASSWORD = "Str0ng!pass";

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final AuthService auth = mock(AuthService.class);
    private final JavaMailSender mail = mock(JavaMailSender.class);
    private final Clock clock = mock(Clock.class);
    private final Instant start = Instant.parse("2026-01-01T00:00:00Z");
    private PasswordResetService service;

    @BeforeEach
    void setUp() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(start);
        when(users.findByGmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(users.findByGmailIgnoreCase(EMAIL)).thenReturn(Optional.of(new AppUser()));
        service = new PasswordResetService(users, auth, mail, "app@example.com", clock, Runnable::run);
    }

    private String sentCode() {
        ArgumentCaptor<SimpleMailMessage> sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        return sent.getValue().getText().replaceAll("(?s)^Your code is (\\d{6}).*", "$1");
    }

    private void assertRejected(String code) {
        assertThrows(IllegalArgumentException.class, () -> service.resetPassword(EMAIL, code, NEW_PASSWORD));
    }

    @Test
    void correctCodeChangesPasswordOnlyOnce() {
        service.requestCode(EMAIL);
        String code = sentCode();
        service.resetPassword(EMAIL, code, NEW_PASSWORD);
        verify(auth).changePassword(EMAIL, NEW_PASSWORD);
        assertRejected(code);
    }

    @Test
    void unknownEmailGetsNothing() {
        service.requestCode("nobody@example.com");
        verify(mail, never()).send(any(SimpleMailMessage.class));
    }

    @Test
    void codeExpires() {
        service.requestCode(EMAIL);
        String code = sentCode();
        when(clock.instant()).thenReturn(start.plus(Duration.ofMinutes(11)));
        assertRejected(code);
    }

    @Test
    void tooManyWrongGuessesLocksTheCode() {
        service.requestCode(EMAIL);
        String code = sentCode();
        for (int i = 0; i < PasswordResetService.MAX_ATTEMPTS; i++) {
            assertRejected("wrong");
        }
        assertRejected(code);
    }

    @Test
    void codesAreRateLimited() {
        for (int i = 0; i < 10; i++) {
            when(clock.instant()).thenReturn(start.plus(Duration.ofMinutes(2L * i)));
            service.requestCode(EMAIL);
            service.requestCode(EMAIL);
        }
        verify(mail, times(PasswordResetService.MAX_CODES_PER_HOUR)).send(any(SimpleMailMessage.class));
    }
}
