package com.datingapp.auth;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Access tokens for the admin panel: admin audience, a {@code role} claim, valid for 2 hours. There is no
 * refresh token; admins sign in again, which keeps stolen admin tokens short-lived.
 */
@Component
public class AdminTokenIssuer {

    public static final Duration TTL = Duration.ofHours(2);

    private final JwtEncoder encoder;
    private final AuthProperties.Jwt properties;
    private final Clock clock;

    AdminTokenIssuer(JwtEncoder encoder, AuthProperties.Jwt properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    public record AdminToken(String accessToken, Instant expiresAt) {
    }

    public AdminToken issue(UUID adminId, String role) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(TTL);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(JwtConfig.ADMIN_AUDIENCE))
                .subject(adminId.toString())
                .issuedAt(now)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("role", role)
                .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new AdminToken(token, expiresAt);
    }
}
