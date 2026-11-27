package com.datingapp.notification;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * Firebase Cloud Messaging (HTTP v1) using a service-account key file. The service account signs a short
 * JWT, which is exchanged for an OAuth access token (cached until shortly before it expires).
 * Created only when {@code app.push.fcm.service-account-file} is set (see {@link PushConfig}).
 */
class FcmPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);
    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final RestClient http;
    private final JsonMapper json;
    private final Clock clock;
    private final String clientEmail;
    private final String projectId;
    private final String tokenUri;
    private final PrivateKey privateKey;

    private String accessToken;
    private Instant accessTokenExpiresAt = Instant.EPOCH;

    FcmPushSender(Path serviceAccountFile, RestClient http, JsonMapper json, Clock clock) {
        this.http = http;
        this.json = json;
        this.clock = clock;
        try {
            JsonNode account = json.readTree(Files.readString(serviceAccountFile));
            this.clientEmail = account.get("client_email").asString();
            this.projectId = account.get("project_id").asString();
            this.tokenUri = account.get("token_uri").asString();
            this.privateKey = parsePrivateKey(account.get("private_key").asString());
        } catch (Exception e) {
            throw new IllegalStateException("Could not read the FCM service account file " + serviceAccountFile, e);
        }
    }

    @Override
    public boolean enabled() {
        return true;
    }

    String projectId() {
        return projectId;
    }

    @Override
    public List<String> send(List<String> tokens, String title, String body, Map<String, String> data) {
        List<String> invalid = new ArrayList<>();
        if (tokens.isEmpty()) {
            return invalid;
        }
        String bearer;
        try {
            bearer = accessToken();
        } catch (Exception e) {
            log.error("Could not get an FCM access token; push skipped", e);
            return invalid;
        }
        for (String token : tokens) {
            Map<String, Object> message = Map.of("message", Map.of(
                    "token", token,
                    "notification", Map.of("title", title, "body", body),
                    "data", data));
            try {
                http.post().uri("https://fcm.googleapis.com/v1/projects/{project}/messages:send", projectId)
                        .header("Authorization", "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(json.writeValueAsString(message))
                        .retrieve().toBodilessEntity();
            } catch (HttpClientErrorException e) {
                // 404 UNREGISTERED / 400 INVALID_ARGUMENT: the app was uninstalled or the token is stale.
                if (e.getStatusCode().value() == 404 || e.getResponseBodyAsString().contains("UNREGISTERED")
                        || e.getResponseBodyAsString().contains("INVALID_ARGUMENT")) {
                    invalid.add(token);
                } else {
                    log.warn("FCM rejected a push: {}", e.getStatusCode());
                }
            } catch (RestClientException e) {
                log.warn("FCM push failed: {}", e.getMessage());
            }
        }
        return invalid;
    }

    private synchronized String accessToken() throws Exception {
        Instant now = clock.instant();
        if (accessToken != null && now.isBefore(accessTokenExpiresAt.minusSeconds(60))) {
            return accessToken;
        }
        SignedJWT assertion = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), new JWTClaimsSet.Builder()
                .issuer(clientEmail)
                .audience(tokenUri)
                .claim("scope", SCOPE)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)))
                .build());
        assertion.sign(new RSASSASigner(privateKey));

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", assertion.serialize());
        String response = http.post().uri(tokenUri).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(String.class);
        JsonNode token = json.readTree(response);
        accessToken = token.get("access_token").asString();
        accessTokenExpiresAt = now.plusSeconds(token.get("expires_in").asLong());
        return accessToken;
    }

    static PrivateKey parsePrivateKey(String pem) throws Exception {
        String base64 = pem.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
    }
}
