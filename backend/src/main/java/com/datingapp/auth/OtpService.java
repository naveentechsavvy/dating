package com.datingapp.auth;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.ratelimit.RateLimiter;
import com.datingapp.user.ContactIdentifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Creates, sends and verifies one-time codes. Codes are 6 digits, expire after {@code app.otp.ttl}, allow
 * {@code app.otp.max-attempts} guesses, and only the newest code for a destination and purpose is valid.
 */
@Service
class OtpService {

    private static final Logger log = LoggerFactory.getLogger(OtpService.class);
    private static final Duration SEND_WINDOW = Duration.ofHours(1);

    private final OtpChallengeRepository challenges;
    private final OtpDelivery delivery;
    private final PasswordEncoder encoder;
    private final RateLimiter rateLimiter;
    private final AuthProperties.Otp properties;
    private final AuthProperties.RateLimits limits;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    OtpService(OtpChallengeRepository challenges, OtpDelivery delivery, PasswordEncoder encoder,
               RateLimiter rateLimiter, AuthProperties.Otp properties, AuthProperties.RateLimits limits,
               Clock clock) {
        this.challenges = challenges;
        this.delivery = delivery;
        this.encoder = encoder;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.limits = limits;
        this.clock = clock;
        if (properties.devFixedCode() != null) {
            log.warn("OTP_DEV_FIXED_CODE is set: every verification code is the fixed development code. "
                    + "Never use this outside local development.");
        }
    }

    /** What the client needs to show the code-entry screen. Never contains the code. */
    record Issued(UUID challengeId, OtpChannel channel, String maskedDestination,
                  Instant expiresAt, Instant resendAvailableAt) {
    }

    record Verified(UUID userId, ContactIdentifier destination) {
    }

    /** Throws {@link ErrorCode#SMS_UNAVAILABLE} if codes cannot be sent to this kind of destination. */
    void assertChannelAvailable(ContactIdentifier destination) {
        if (destination.type() == ContactIdentifier.Type.PHONE && !properties.smsMockEnabled()) {
            throw new ApiException(ErrorCode.SMS_UNAVAILABLE);
        }
    }

    /** Throws {@link ErrorCode#OTP_RESEND_TOO_SOON} if a code was sent to this destination very recently. */
    @Transactional(readOnly = true)
    void assertCooldownElapsed(ContactIdentifier destination, OtpPurpose purpose) {
        latest(destination, purpose).ifPresent(latest -> {
            if (resendAvailableAt(latest).isAfter(clock.instant())) {
                throw new ApiException(ErrorCode.OTP_RESEND_TOO_SOON);
            }
        });
    }

    /**
     * Creates a challenge and sends its code. When {@code userId} is null the challenge is a decoy: it is
     * stored (so cooldowns and responses look identical) but nothing is sent and it can never be verified.
     */
    @Transactional
    Issued issue(UUID userId, ContactIdentifier destination, OtpPurpose purpose) {
        assertChannelAvailable(destination);
        assertCooldownElapsed(destination, purpose);
        rateLimiter.consume("otp-send", destination.value(), limits.otpSendPerDestination(), SEND_WINDOW);

        Instant now = clock.instant();
        challenges.expireOpen(destination.value(), purpose, now);
        String code = properties.devFixedCode() != null
                ? properties.devFixedCode()
                : "%06d".formatted(random.nextInt(1_000_000));
        OtpChallenge challenge = challenges.save(new OtpChallenge(userId, channelFor(destination),
                destination.value(), purpose, encoder.encode(code), properties.maxAttempts(), now,
                now.plus(properties.ttl())));

        if (userId != null) {
            try {
                delivery.send(challenge.getChannel(), destination.value(), purpose, code);
            } catch (RuntimeException e) {
                log.error("Failed to deliver {} code to {}", purpose, destination, e);
                throw new ApiException(ErrorCode.OTP_DELIVERY_FAILED);
            }
        }
        return toIssued(challenge, destination);
    }

    /** Returns the still-open challenge sent moments ago, or issues a new one. Avoids cooldown errors on re-login. */
    @Transactional
    Issued reuseRecentOrIssue(UUID userId, ContactIdentifier destination, OtpPurpose purpose) {
        Instant now = clock.instant();
        Optional<OtpChallenge> recent = latest(destination, purpose)
                .filter(c -> c.isOpen(now) && !c.attemptsExhausted() && userId.equals(c.getUserId())
                        && resendAvailableAt(c).isAfter(now));
        return recent.map(c -> toIssued(c, destination)).orElseGet(() -> issue(userId, destination, purpose));
    }

    /** Sends a fresh code for the same destination and purpose as an earlier challenge. */
    @Transactional
    Issued resend(UUID challengeId) {
        OtpChallenge previous = challenges.findById(challengeId)
                .orElseThrow(() -> new ApiException(ErrorCode.OTP_EXPIRED));
        return issue(previous.getUserId(), destinationOf(previous), previous.getPurpose());
    }

    @Transactional(readOnly = true)
    Optional<OtpChallenge> find(UUID challengeId) {
        return challenges.findById(challengeId);
    }

    /**
     * Checks a code. Wrong guesses are committed even though an exception is thrown, so the attempt limit
     * cannot be bypassed. On success the challenge (and any other open one for the destination) is closed.
     */
    @Transactional(noRollbackFor = ApiException.class)
    Verified verify(UUID challengeId, String code, OtpPurpose purpose) {
        Instant now = clock.instant();
        OtpChallenge challenge = challenges.findForUpdate(challengeId)
                .filter(c -> c.getPurpose() == purpose)
                .orElseThrow(() -> new ApiException(ErrorCode.OTP_EXPIRED));
        if (!challenge.isOpen(now)) {
            throw new ApiException(ErrorCode.OTP_EXPIRED);
        }
        if (challenge.attemptsExhausted()) {
            throw new ApiException(ErrorCode.OTP_ATTEMPTS_EXCEEDED);
        }
        boolean matches = code != null && encoder.matches(code, challenge.getCodeHash());
        if (!matches || challenge.getUserId() == null) {
            boolean exhausted = challenge.recordFailedAttempt();
            throw new ApiException(exhausted ? ErrorCode.OTP_ATTEMPTS_EXCEEDED : ErrorCode.OTP_INVALID);
        }
        challenge.consume(now);
        challenges.expireOpen(challenge.getDestination(), purpose, now);
        return new Verified(challenge.getUserId(), destinationOf(challenge));
    }

    private Optional<OtpChallenge> latest(ContactIdentifier destination, OtpPurpose purpose) {
        return challenges.findFirstByDestinationAndPurposeOrderByCreatedAtDesc(destination.value(), purpose);
    }

    private Instant resendAvailableAt(OtpChallenge challenge) {
        return challenge.getCreatedAt().plus(properties.resendCooldown());
    }

    private Issued toIssued(OtpChallenge c, ContactIdentifier destination) {
        return new Issued(c.getId(), c.getChannel(), destination.masked(), c.getExpiresAt(), resendAvailableAt(c));
    }

    private static OtpChannel channelFor(ContactIdentifier destination) {
        return destination.type() == ContactIdentifier.Type.EMAIL ? OtpChannel.EMAIL : OtpChannel.SMS;
    }

    private static ContactIdentifier destinationOf(OtpChallenge challenge) {
        ContactIdentifier.Type type = challenge.getChannel() == OtpChannel.EMAIL
                ? ContactIdentifier.Type.EMAIL : ContactIdentifier.Type.PHONE;
        return new ContactIdentifier(type, challenge.getDestination());
    }
}
