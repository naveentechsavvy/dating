package com.datingapp.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

/** Configuration records for the auth module (see {@code app.*} in application.yml). */
final class AuthProperties {

    private AuthProperties() {
    }

    @ConfigurationProperties(prefix = "app.jwt")
    record Jwt(String secret, String issuer, Duration accessTokenTtl, Duration refreshTokenTtl) {

        static final int MIN_SECRET_BYTES = 32;

        Jwt {
            if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
                throw new IllegalStateException(
                        "app.jwt.secret (JWT_SECRET) must be set to at least " + MIN_SECRET_BYTES + " bytes");
            }
            if (secret.contains("CHANGE_ME")) {
                throw new IllegalStateException("app.jwt.secret (JWT_SECRET) still has the placeholder from .env.example");
            }
        }
    }

    @ConfigurationProperties(prefix = "app.otp")
    record Otp(Duration ttl, int maxAttempts, Duration resendCooldown, String mailFrom, boolean smsMockEnabled,
               String devFixedCode) {

        /**
         * Development only: when set, every code is this value instead of a random one. Allowed only together
         * with the SMS mock, so it can never be left on in an environment that sends real codes.
         */
        Otp {
            devFixedCode = devFixedCode == null || devFixedCode.isBlank() ? null : devFixedCode.strip();
            if (devFixedCode != null) {
                if (!devFixedCode.matches("\\d{6}")) {
                    throw new IllegalStateException("app.otp.dev-fixed-code (OTP_DEV_FIXED_CODE) must be 6 digits");
                }
                if (!smsMockEnabled) {
                    throw new IllegalStateException("app.otp.dev-fixed-code (OTP_DEV_FIXED_CODE) is for local "
                            + "development only and requires OTP_SMS_MOCK_ENABLED=true");
                }
            }
        }
    }

    @ConfigurationProperties(prefix = "app.legal")
    record Legal(String policyVersion) {
    }

    @ConfigurationProperties(prefix = "app.rate-limit")
    record RateLimits(int registerPerIp, int loginFailuresPerAccount, int loginPerIp,
                      int otpSendPerDestination, int passwordResetPerAccount, int passwordResetPerIp) {
    }
}
