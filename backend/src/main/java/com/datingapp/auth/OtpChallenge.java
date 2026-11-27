package com.datingapp.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * A one-time code sent to an email address or phone number. Only the BCrypt hash of the code is stored.
 * {@code userId} is null for "decoy" challenges created for unknown accounts (see
 * {@link AuthService#forgotPassword}); those can never be verified.
 */
@Entity
@Table(name = "otp_challenges")
class OtpChallenge {

    @Id
    private UUID id;

    private UUID userId;

    @Enumerated(EnumType.STRING)
    private OtpChannel channel;

    private String destination;

    @Enumerated(EnumType.STRING)
    private OtpPurpose purpose;

    private String codeHash;
    private short attempts;
    private short maxAttempts;
    private Instant expiresAt;
    private Instant consumedAt;

    @Column(updatable = false)
    private Instant createdAt;

    protected OtpChallenge() {
    }

    OtpChallenge(UUID userId, OtpChannel channel, String destination, OtpPurpose purpose, String codeHash,
                 int maxAttempts, Instant now, Instant expiresAt) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.channel = channel;
        this.destination = destination;
        this.purpose = purpose;
        this.codeHash = codeHash;
        this.maxAttempts = (short) maxAttempts;
        this.createdAt = now;
        this.expiresAt = expiresAt;
    }

    boolean isOpen(Instant now) {
        return consumedAt == null && expiresAt.isAfter(now);
    }

    boolean attemptsExhausted() {
        return attempts >= maxAttempts;
    }

    /** Records a wrong code and returns true if no attempts remain. */
    boolean recordFailedAttempt() {
        attempts++;
        return attemptsExhausted();
    }

    void consume(Instant now) {
        consumedAt = now;
    }

    UUID getId() {
        return id;
    }

    UUID getUserId() {
        return userId;
    }

    OtpChannel getChannel() {
        return channel;
    }

    String getDestination() {
        return destination;
    }

    OtpPurpose getPurpose() {
        return purpose;
    }

    String getCodeHash() {
        return codeHash;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
