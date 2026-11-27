package com.datingapp.user;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ValidationException;

import java.nio.charset.StandardCharsets;

/**
 * Password rules: 8 or more characters, at least one letter and one digit, and at most 72 bytes
 * (the BCrypt input limit, so no part of a long password is silently ignored).
 */
public final class PasswordPolicy {

    public static final String RULE_MESSAGE = "Use at least 8 characters, including a letter and a number.";
    private static final int MIN_LENGTH = 8;
    private static final int MAX_BYTES = 72;

    private PasswordPolicy() {
    }

    public static void validate(String password, String field) {
        if (password == null || password.length() < MIN_LENGTH
                || password.chars().noneMatch(Character::isLetter)
                || password.chars().noneMatch(Character::isDigit)) {
            throw new ValidationException(new ApiError.FieldViolation(field, RULE_MESSAGE));
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new ValidationException(new ApiError.FieldViolation(field, "The password is too long."));
        }
    }
}
