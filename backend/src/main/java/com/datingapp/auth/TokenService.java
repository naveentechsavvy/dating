package com.datingapp.auth;

import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.web.ClientInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Issues short-lived JWT access tokens and long-lived, rotating, opaque refresh tokens.
 */
@Service
class TokenService {

    private static final Logger log = LoggerFactory.getLogger(TokenService.class);
    private static final int REFRESH_TOKEN_BYTES = 32;

    private final JwtEncoder jwtEncoder;
    private final RefreshTokenRepository refreshTokens;
    private final AuthProperties.Jwt properties;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    TokenService(JwtEncoder jwtEncoder, RefreshTokenRepository refreshTokens, AuthProperties.Jwt properties,
                 Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.refreshTokens = refreshTokens;
        this.properties = properties;
        this.clock = clock;
    }

    record TokenPair(String accessToken, Instant accessTokenExpiresAt,
                     String refreshToken, Instant refreshTokenExpiresAt) {
    }

    record Rotation(UUID userId, TokenPair tokens) {
    }

    /** Starts a new session (a new refresh-token family). */
    @Transactional
    TokenPair issue(UUID userId, ClientInfo client) {
        return createPair(userId, UUID.randomUUID(), client, null);
    }

    /**
     * Exchanges a refresh token for a new pair. Presenting a token that was already rotated means it was
     * copied (or the client misbehaved), so the whole family is revoked and the user must sign in again.
     */
    @Transactional(noRollbackFor = ApiException.class)
    Rotation rotate(String rawRefreshToken, ClientInfo client) {
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findByTokenHash(hash(rawRefreshToken))
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_REFRESH_TOKEN));
        if (current.isRevoked()) {
            int revoked = refreshTokens.revokeFamily(current.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {}; revoked {} active token(s) in the family",
                    current.getUserId(), revoked);
            throw new ApiException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        if (current.isExpired(now)) {
            throw new ApiException(ErrorCode.INVALID_REFRESH_TOKEN);
        }
        TokenPair pair = createPair(current.getUserId(), current.getFamilyId(), client, current);
        return new Rotation(current.getUserId(), pair);
    }

    /** Ends one session (the token's family). Unknown tokens are ignored so logout is idempotent. */
    @Transactional
    void revokeSession(String rawRefreshToken) {
        refreshTokens.findByTokenHash(hash(rawRefreshToken))
                .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), clock.instant()));
    }

    @Transactional
    void revokeAllSessions(UUID userId) {
        refreshTokens.revokeAllForUser(userId, clock.instant());
    }

    private TokenPair createPair(UUID userId, UUID familyId, ClientInfo client, RefreshToken predecessor) {
        Instant now = clock.instant();
        Instant accessExpiresAt = now.plus(properties.accessTokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(JwtConfig.USER_AUDIENCE))
                .subject(userId.toString())
                .issuedAt(now)
                .expiresAt(accessExpiresAt)
                .id(UUID.randomUUID().toString())
                .claim("scope", "user")
                .build();
        String accessToken = jwtEncoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        random.nextBytes(bytes);
        String rawRefresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant refreshExpiresAt = now.plus(properties.refreshTokenTtl());
        RefreshToken successor = refreshTokens.save(new RefreshToken(userId, hash(rawRefresh), familyId, now,
                refreshExpiresAt, client.userAgent(), client.ip()));
        if (predecessor != null) {
            predecessor.rotateTo(successor, now);
        }
        return new TokenPair(accessToken, accessExpiresAt, rawRefresh, refreshExpiresAt);
    }

    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((rawToken == null ? "" : rawToken).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
