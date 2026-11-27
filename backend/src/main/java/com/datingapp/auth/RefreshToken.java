package com.datingapp.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * A refresh token, stored only as its SHA-256 hash. Each refresh rotates the token; all tokens descending
 * from one sign-in share a {@code familyId}, so reuse of a rotated token revokes the whole family.
 */
@Entity
@Table(name = "refresh_tokens")
class RefreshToken {

    @Id
    private UUID id;

    private UUID userId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(length = 64)
    private String tokenHash;

    private UUID familyId;
    private Instant expiresAt;
    private Instant revokedAt;
    private UUID replacedById;
    private String deviceInfo;
    private String createdIp;

    @Column(updatable = false)
    private Instant createdAt;

    protected RefreshToken() {
    }

    RefreshToken(UUID userId, String tokenHash, UUID familyId, Instant now, Instant expiresAt,
                 String deviceInfo, String createdIp) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.familyId = familyId;
        this.createdAt = now;
        this.expiresAt = expiresAt;
        this.deviceInfo = deviceInfo;
        this.createdIp = createdIp;
    }

    boolean isRevoked() {
        return revokedAt != null;
    }

    boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    void rotateTo(RefreshToken successor, Instant now) {
        revokedAt = now;
        replacedById = successor.id;
    }

    UUID getUserId() {
        return userId;
    }

    UUID getFamilyId() {
        return familyId;
    }
}
