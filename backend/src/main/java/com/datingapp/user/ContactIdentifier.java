package com.datingapp.user;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ValidationException;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A normalised email address (lower case) or phone number (E.164, e.g. +919876543210)
 * that identifies an account.
 */
public record ContactIdentifier(Type type, String value) {

    public enum Type { EMAIL, PHONE }

    // Deliberately simple: the address is proven by the OTP, not by a regular expression.
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]+\\.[^@\\s]{2,}$");
    private static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{6,14}$");
    private static final Pattern PHONE_SEPARATORS = Pattern.compile("[\\s().-]");

    /**
     * Parses user input: anything containing {@code @} is treated as an email address, everything else as a
     * phone number in international format.
     *
     * @throws ValidationException if the value is neither a valid email address nor an E.164 phone number
     */
    public static ContactIdentifier parse(String raw, String field) {
        String input = raw == null ? "" : raw.trim();
        if (input.contains("@")) {
            String email = input.toLowerCase(Locale.ROOT);
            if (email.length() <= 254 && EMAIL.matcher(email).matches()) {
                return new ContactIdentifier(Type.EMAIL, email);
            }
            throw invalid(field, "Enter a valid email address.");
        }
        String phone = PHONE_SEPARATORS.matcher(input).replaceAll("");
        if (E164.matcher(phone).matches()) {
            return new ContactIdentifier(Type.PHONE, phone);
        }
        throw invalid(field, "Enter an email address or a phone number with country code, e.g. +91 98765 43210.");
    }

    /** Masked form safe to show back to the user, e.g. {@code j***@example.com} or {@code +91******3210}. */
    public String masked() {
        if (type == Type.EMAIL) {
            int at = value.indexOf('@');
            return value.charAt(0) + "***" + value.substring(at);
        }
        int visible = 4;
        return value.substring(0, 3) + "*".repeat(Math.max(0, value.length() - 3 - visible))
                + value.substring(value.length() - visible);
    }

    private static ValidationException invalid(String field, String message) {
        return new ValidationException(new ApiError.FieldViolation(field, message));
    }

    @Override
    public String toString() {
        // Avoid writing full contact details to logs.
        return "ContactIdentifier[" + type + ", " + masked() + "]";
    }
}
