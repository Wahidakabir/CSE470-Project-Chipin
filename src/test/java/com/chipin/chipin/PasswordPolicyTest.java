package com.chipin.chipin;

import com.chipin.chipin.service.PasswordPolicy;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// Password rules for sign-up. Pure string checks, no database.
class PasswordPolicyTest {

    @Test
    void acceptsAPasswordThatMeetsEveryRule() {
        assertTrue(PasswordPolicy.isStrongEnough("Chipin@123"));
        assertNull(PasswordPolicy.message("Chipin@123"));
    }

    @Test
    void rejectsShortPasswords() {
        assertFalse(PasswordPolicy.isStrongEnough("Ab1!"));
        assertTrue(PasswordPolicy.message("Ab1!xyz").contains("at least 8 characters"));
    }

    @Test
    void rejectsMissingLowercase() {
        assertTrue(PasswordPolicy.message("CHIPIN@123").contains("one lowercase letter"));
    }

    @Test
    void rejectsMissingUppercase() {
        assertTrue(PasswordPolicy.message("chipin@123").contains("one uppercase letter"));
    }

    @Test
    void rejectsMissingNumber() {
        assertTrue(PasswordPolicy.message("Chipin@abc").contains("one number"));
    }

    @Test
    void rejectsMissingSymbol() {
        assertTrue(PasswordPolicy.message("Chipin1234").contains("one symbol"));
    }

    @Test
    void rejectsSpacesAndOverlongPasswords() {
        assertTrue(PasswordPolicy.message("Chipin @123").contains("no spaces"));
        assertFalse(PasswordPolicy.isStrongEnough("Aa1!" + "x".repeat(61)));
        assertTrue(PasswordPolicy.isStrongEnough("Aa1!" + "x".repeat(60)));
    }

    @Test
    void listsEveryProblemAtOnce() {
        String message = PasswordPolicy.message("abc");

        assertTrue(message.contains("at least 8 characters"));
        assertTrue(message.contains("one uppercase letter"));
        assertTrue(message.contains("one number"));
        assertTrue(message.contains("one symbol"));
        assertFalse(message.contains("one lowercase letter"));
    }

    @Test
    void handlesEmptyAndMissingPasswords() {
        assertEquals("Enter a password.", PasswordPolicy.message(null));
        assertEquals("Enter a password.", PasswordPolicy.message(""));
    }
}
