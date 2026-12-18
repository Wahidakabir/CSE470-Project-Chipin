package com.chipin.chipin.service;

import java.util.ArrayList;
import java.util.List;

// The rules a new password must follow. Used when someone signs up.
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 64;

    private PasswordPolicy() {
    }

    // Returns what is wrong with the password, in plain words. Empty means it is strong enough.
    public static List<String> problems(String password) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.isEmpty()) {
            problems.add("Enter a password.");
            return problems;
        }
        if (password.length() < MIN_LENGTH) {
            problems.add("at least " + MIN_LENGTH + " characters");
        }
        if (password.length() > MAX_LENGTH) {
            problems.add("no more than " + MAX_LENGTH + " characters");
        }
        if (password.chars().noneMatch(Character::isLowerCase)) {
            problems.add("one lowercase letter");
        }
        if (password.chars().noneMatch(Character::isUpperCase)) {
            problems.add("one uppercase letter");
        }
        if (password.chars().noneMatch(Character::isDigit)) {
            problems.add("one number");
        }
        if (password.chars().noneMatch(PasswordPolicy::isSymbol)) {
            problems.add("one symbol, like ! @ # $ %");
        }
        if (password.chars().anyMatch(Character::isWhitespace)) {
            problems.add("no spaces");
        }
        return problems;
    }

    public static boolean isStrongEnough(String password) {
        return problems(password).isEmpty();
    }

    // A message ready to show on the sign-up page, or null when the password is fine.
    public static String message(String password) {
        List<String> problems = problems(password);
        if (problems.isEmpty()) {
            return null;
        }
        if (password == null || password.isEmpty()) {
            return problems.get(0);
        }
        return "Password needs " + String.join(", ", problems) + ".";
    }

    private static boolean isSymbol(int c) {
        return !Character.isLetterOrDigit(c) && !Character.isWhitespace(c);
    }
}
