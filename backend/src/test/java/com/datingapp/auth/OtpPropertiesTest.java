package com.datingapp.auth;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OtpPropertiesTest {

    private static AuthProperties.Otp otp(boolean smsMock, String fixedCode) {
        return new AuthProperties.Otp(Duration.ofMinutes(10), 5, Duration.ofSeconds(60), "no-reply@test.local",
                smsMock, fixedCode);
    }

    @Test
    void fixedCodeIsOffByDefault() {
        assertThat(otp(false, null).devFixedCode()).isNull();
        assertThat(otp(true, "  ").devFixedCode()).isNull();
    }

    @Test
    void fixedCodeIsAllowedOnlyWithTheSmsMock() {
        assertThat(otp(true, "123456").devFixedCode()).isEqualTo("123456");
        assertThatThrownBy(() -> otp(false, "123456"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("OTP_SMS_MOCK_ENABLED");
    }

    @Test
    void fixedCodeMustBeSixDigits() {
        assertThatThrownBy(() -> otp(true, "1234")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> otp(true, "abcdef")).isInstanceOf(IllegalStateException.class);
    }
}
