package com.datingapp.user;

import com.datingapp.common.exception.ValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContactIdentifierTest {

    @Test
    void emailIsTrimmedAndLowerCased() {
        ContactIdentifier id = ContactIdentifier.parse("  Asha.R@Example.COM ", "identifier");

        assertThat(id.type()).isEqualTo(ContactIdentifier.Type.EMAIL);
        assertThat(id.value()).isEqualTo("asha.r@example.com");
        assertThat(id.masked()).isEqualTo("a***@example.com");
    }

    @Test
    void phoneSeparatorsAreRemoved() {
        ContactIdentifier id = ContactIdentifier.parse("+91 (98765) 43-210", "identifier");

        assertThat(id.type()).isEqualTo(ContactIdentifier.Type.PHONE);
        assertThat(id.value()).isEqualTo("+919876543210");
        assertThat(id.masked()).isEqualTo("+91******3210");
        assertThat(id.toString()).doesNotContain("9876543210");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "plainaddress", "a@b", "@example.com", "9876543210", "+0123456789", "+12345"})
    void invalidValuesAreRejected(String raw) {
        assertThatThrownBy(() -> ContactIdentifier.parse(raw, "identifier"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    void passwordPolicyRequiresLetterDigitAndLength() {
        PasswordPolicy.validate("abcdefg1", "password");
        assertThatThrownBy(() -> PasswordPolicy.validate("abcdefgh", "password"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("12345678", "password"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("a1", "password"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> PasswordPolicy.validate("a1" + "é".repeat(40), "password"))
                .isInstanceOf(ValidationException.class);
    }
}
