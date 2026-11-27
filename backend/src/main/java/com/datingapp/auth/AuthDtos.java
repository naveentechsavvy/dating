package com.datingapp.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/** Request and response bodies for {@link AuthController}. */
public final class AuthDtos {

    private AuthDtos() {
    }

    private static final String CODE_PATTERN = "^[0-9]{6}$";
    private static final String CODE_MESSAGE = "Enter the 6-digit code.";

    public record RegisterRequest(
            @Schema(description = "Email address, or phone number in international format (+countrycode...)")
            @NotBlank @Size(max = 254) String identifier,
            @NotNull @Size(max = 128) String password,
            @AssertTrue(message = "You must accept the Terms and Privacy Policy.") boolean acceptTerms) {
    }

    public record VerifyOtpRequest(
            @NotNull UUID challengeId,
            @NotNull @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code) {
    }

    public record ResendOtpRequest(@NotNull UUID challengeId) {
    }

    public record LoginRequest(
            @NotBlank @Size(max = 254) String identifier,
            @NotNull @Size(max = 128) String password) {
    }

    public record RefreshRequest(@NotBlank @Size(max = 128) String refreshToken) {
    }

    public record ForgotPasswordRequest(@NotBlank @Size(max = 254) String identifier) {
    }

    public record ResetPasswordRequest(
            @NotNull UUID challengeId,
            @NotNull @Pattern(regexp = CODE_PATTERN, message = CODE_MESSAGE) String code,
            @NotNull @Size(max = 128) String newPassword) {
    }

    /** A code was sent. The client shows the code-entry screen for {@code challengeId}. */
    public record OtpChallengeResponse(UUID challengeId, OtpChannel channel, String maskedDestination,
                                       Instant expiresAt, Instant resendAvailableAt) {

        static OtpChallengeResponse from(OtpService.Issued issued) {
            return new OtpChallengeResponse(issued.challengeId(), issued.channel(), issued.maskedDestination(),
                    issued.expiresAt(), issued.resendAvailableAt());
        }
    }

    public record TokenResponse(String tokenType, String accessToken, Instant accessTokenExpiresAt,
                                String refreshToken, Instant refreshTokenExpiresAt) {

        static TokenResponse from(TokenService.TokenPair pair) {
            return new TokenResponse("Bearer", pair.accessToken(), pair.accessTokenExpiresAt(),
                    pair.refreshToken(), pair.refreshTokenExpiresAt());
        }
    }

    public enum AuthStatus { AUTHENTICATED, VERIFICATION_REQUIRED }

    /**
     * Result of signing in. {@code AUTHENTICATED} carries {@code userId} and {@code tokens};
     * {@code VERIFICATION_REQUIRED} (account not yet verified) carries {@code verification}.
     */
    public record AuthResponse(AuthStatus status, UUID userId, TokenResponse tokens,
                               OtpChallengeResponse verification) {

        static AuthResponse authenticated(UUID userId, TokenService.TokenPair pair) {
            return new AuthResponse(AuthStatus.AUTHENTICATED, userId, TokenResponse.from(pair), null);
        }

        static AuthResponse verificationRequired(OtpService.Issued issued) {
            return new AuthResponse(AuthStatus.VERIFICATION_REQUIRED, null, null,
                    OtpChallengeResponse.from(issued));
        }
    }
}
