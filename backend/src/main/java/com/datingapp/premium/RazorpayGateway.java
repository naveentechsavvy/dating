package com.datingapp.premium;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

/**
 * Razorpay (Orders API + webhooks). Available only when {@code RAZORPAY_KEY_ID}, {@code RAZORPAY_KEY_SECRET}
 * and {@code RAZORPAY_WEBHOOK_SECRET} are all set; otherwise purchases are reported as unavailable.
 */
@Component
class RazorpayGateway {

    static final String PROVIDER = "RAZORPAY";

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final JsonMapper json;
    private final RestClient http = RestClient.create("https://api.razorpay.com");

    RazorpayGateway(@Value("${app.payments.razorpay.key-id:}") String keyId,
                    @Value("${app.payments.razorpay.key-secret:}") String keySecret,
                    @Value("${app.payments.razorpay.webhook-secret:}") String webhookSecret,
                    JsonMapper json) {
        this.keyId = keyId;
        this.keySecret = keySecret;
        this.webhookSecret = webhookSecret;
        this.json = json;
    }

    boolean configured() {
        return !keyId.isBlank() && !keySecret.isBlank() && !webhookSecret.isBlank();
    }

    String keyId() {
        return keyId;
    }

    /** Creates an order and returns its id. The client opens Razorpay Checkout with it. */
    String createOrder(long amountMinor, String currency, String receipt, Map<String, String> notes) {
        String auth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
        String response = http.post().uri("/v1/orders")
                .header("Authorization", "Basic " + auth)
                .contentType(MediaType.APPLICATION_JSON)
                .body(json.writeValueAsString(Map.of("amount", amountMinor, "currency", currency, "receipt", receipt,
                        "notes", notes)))
                .retrieve().body(String.class);
        return json.readTree(response).get("id").asString();
    }

    /** Checks the {@code X-Razorpay-Signature} header: HMAC-SHA256 of the raw body with the webhook secret. */
    boolean signatureValid(String rawBody, String signature) {
        if (!configured() || signature == null || rawBody == null) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8));
            byte[] given = HexFormat.of().parseHex(signature);
            return MessageDigest.isEqual(expected, given); // constant-time comparison
        } catch (IllegalArgumentException e) {
            return false; // not hex
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    JsonNode parse(String rawBody) {
        return json.readTree(rawBody);
    }
}
