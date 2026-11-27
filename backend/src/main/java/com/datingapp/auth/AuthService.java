package com.datingapp.auth;

import com.datingapp.auth.AuthDtos.AuthResponse;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.ratelimit.RateLimiter;
import com.datingapp.common.web.ClientInfo;
import com.datingapp.user.ContactIdentifier;
import com.datingapp.user.PasswordPolicy;
import com.datingapp.user.UserAccount;
import com.datingapp.user.UserService;
import com.datingapp.user.UserStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * Sign-up, sign-in, sessions and password reset.
 *
 * <p>Methods here are deliberately not one big transaction: {@link OtpService#verify} must commit failed
 * attempts even when the request fails, so each step runs in its own transaction.
 */
@Service
class AuthService {

    private static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    private static final Duration HOUR = Duration.ofHours(1);

    private final UserService userService;
    private final OtpService otpService;
    private final TokenService tokenService;
    private final RateLimiter rateLimiter;
    private final AuthProperties.RateLimits limits;
    private final AuthProperties.Legal legal;

    AuthService(UserService userService, OtpService otpService, TokenService tokenService, RateLimiter rateLimiter,
                AuthProperties.RateLimits limits, AuthProperties.Legal legal) {
        this.userService = userService;
        this.otpService = otpService;
        this.tokenService = tokenService;
        this.rateLimiter = rateLimiter;
        this.limits = limits;
        this.legal = legal;
    }

    /** Creates an unverified account and sends a verification code. */
    public OtpService.Issued register(String rawIdentifier, String password, ClientInfo client) {
        ContactIdentifier identifier = ContactIdentifier.parse(rawIdentifier, "identifier");
        PasswordPolicy.validate(password, "password");
        otpService.assertChannelAvailable(identifier);
        rateLimiter.consume("register-ip", client.ip(), limits.registerPerIp(), HOUR);
        // An existing verified account must get "already exists", not a cooldown error from its last code.
        boolean verifiedAccountExists = userService.findAccount(identifier)
                .filter(a -> a.status() != UserStatus.PENDING_VERIFICATION).isPresent();
        if (verifiedAccountExists) {
            throw new ApiException(ErrorCode.ACCOUNT_ALREADY_EXISTS);
        }
        otpService.assertCooldownElapsed(identifier, OtpPurpose.REGISTRATION);

        UserAccount account = userService.registerPending(identifier, password, legal.policyVersion());
        return otpService.issue(account.id(), identifier, OtpPurpose.REGISTRATION);
    }

    /** Verifies the sign-up code, activates the account and signs the user in. */
    public AuthResponse verifyRegistration(UUID challengeId, String code, ClientInfo client) {
        OtpService.Verified verified = otpService.verify(challengeId, code, OtpPurpose.REGISTRATION);
        UserAccount account = userService.markContactVerified(verified.userId(), verified.destination().type());
        UserService.assertInGoodStanding(account.status());
        return startSession(account.id(), client);
    }

    /** Sends a new code for an earlier registration or password-reset challenge. */
    public OtpService.Issued resendOtp(UUID challengeId) {
        OtpChallenge previous = otpService.find(challengeId)
                .orElseThrow(() -> new ApiException(ErrorCode.OTP_EXPIRED));
        boolean registrationAlreadyDone = previous.getPurpose() == OtpPurpose.REGISTRATION
                && (previous.getUserId() == null
                || userService.getAccount(previous.getUserId()).status() != UserStatus.PENDING_VERIFICATION);
        if (registrationAlreadyDone) {
            throw new ApiException(ErrorCode.OTP_EXPIRED);
        }
        return otpService.resend(challengeId);
    }

    /**
     * Signs in with a password. Unverified accounts get a verification code instead of tokens.
     * Repeated failures for one account are throttled, as are attempts from one IP address.
     */
    public AuthResponse login(String rawIdentifier, String password, ClientInfo client) {
        rateLimiter.consume("login-ip", client.ip(), limits.loginPerIp(), LOGIN_WINDOW);
        ContactIdentifier identifier = ContactIdentifier.parse(rawIdentifier, "identifier");
        rateLimiter.checkNotExceeded("login-fail", identifier.value(), limits.loginFailuresPerAccount());

        UserAccount account;
        try {
            account = userService.authenticate(identifier, password);
        } catch (ApiException e) {
            if (e.getErrorCode() == ErrorCode.INVALID_CREDENTIALS) {
                rateLimiter.record("login-fail", identifier.value(), LOGIN_WINDOW);
            }
            throw e;
        }
        rateLimiter.reset("login-fail", identifier.value());

        if (account.status() == UserStatus.PENDING_VERIFICATION) {
            return AuthResponse.verificationRequired(
                    otpService.reuseRecentOrIssue(account.id(), identifier, OtpPurpose.REGISTRATION));
        }
        return startSession(account.id(), client);
    }

    /** Rotates the refresh token. Sessions of suspended, banned or deleted accounts are ended. */
    public AuthResponse refresh(String refreshToken, ClientInfo client) {
        TokenService.Rotation rotation = tokenService.rotate(refreshToken, client);
        UserAccount account = userService.getAccount(rotation.userId());
        try {
            UserService.assertInGoodStanding(account.status());
        } catch (ApiException e) {
            tokenService.revokeAllSessions(account.id());
            throw e;
        }
        return AuthResponse.authenticated(account.id(), rotation.tokens());
    }

    /** Ends the session that owns this refresh token. The access token simply expires (15 minutes). */
    public void logout(String refreshToken) {
        tokenService.revokeSession(refreshToken);
    }

    /**
     * Starts a password reset. The response is the same whether or not an account exists, so this cannot be
     * used to discover who is registered: unknown identifiers get a decoy challenge that is never sent.
     */
    public OtpService.Issued forgotPassword(String rawIdentifier, ClientInfo client) {
        ContactIdentifier identifier = ContactIdentifier.parse(rawIdentifier, "identifier");
        otpService.assertChannelAvailable(identifier);
        rateLimiter.consume("reset-ip", client.ip(), limits.passwordResetPerIp(), HOUR);
        rateLimiter.consume("reset-account", identifier.value(), limits.passwordResetPerAccount(), HOUR);

        Optional<UserAccount> account = userService.findAccount(identifier);
        UUID userId = account.map(UserAccount::id).orElse(null);
        return otpService.issue(userId, identifier, OtpPurpose.PASSWORD_RESET);
    }

    /**
     * Sets a new password after the reset code is verified, then signs the user out everywhere.
     * Proving the code also proves ownership of the email or phone, so an unverified account is verified.
     */
    public void resetPassword(UUID challengeId, String code, String newPassword) {
        PasswordPolicy.validate(newPassword, "newPassword");
        OtpService.Verified verified = otpService.verify(challengeId, code, OtpPurpose.PASSWORD_RESET);
        userService.changePassword(verified.userId(), newPassword);
        userService.markContactVerified(verified.userId(), verified.destination().type());
        tokenService.revokeAllSessions(verified.userId());
        rateLimiter.reset("login-fail", verified.destination().value());
    }

    private AuthResponse startSession(UUID userId, ClientInfo client) {
        userService.recordLogin(userId);
        return AuthResponse.authenticated(userId, tokenService.issue(userId, client));
    }
}
