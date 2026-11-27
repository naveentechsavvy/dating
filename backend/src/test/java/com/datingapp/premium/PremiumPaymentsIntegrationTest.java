package com.datingapp.premium;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.People;
import com.datingapp.support.People.Spec;
import com.datingapp.support.RecordingOtpDelivery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Payments with a (test) Razorpay configuration. No real Razorpay call is made: the pending subscription
 * that checkout would create is inserted directly, then signed webhooks drive it.
 */
@SpringBootTest(properties = {
        "app.payments.razorpay.key-id=rzp_test_key",
        "app.payments.razorpay.key-secret=test-key-secret",
        "app.payments.razorpay.webhook-secret=" + PremiumPaymentsIntegrationTest.WEBHOOK_SECRET,
        "app.premium.free-daily-likes=1"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PremiumPaymentsIntegrationTest {

    static final String WEBHOOK_SECRET = "test-webhook-secret";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    @Autowired
    private JdbcTemplate jdbc;

    private People people;

    @BeforeEach
    void setUp() {
        people = new People(mvc, otp);
    }

    @Test
    void freeAccountsHaveADailyLikeLimit() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        Session sam = people.create(Spec.of("Sam", "MAN", "WOMAN").kmNorth(3));

        people.swipe(asha, ravi.userId(), "LIKE").andExpect(status().isOk());
        people.swipe(asha, sam.userId(), "LIKE")
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("DAILY_LIKE_LIMIT"));
        // Passing is never limited.
        people.swipe(asha, sam.userId(), "PASS").andExpect(status().isOk());
    }

    @Test
    void onlyASignedWebhookForTheRightAmountActivatesPremium() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        people.swipe(ravi, asha.userId(), "LIKE");
        UUID userId = UUID.fromString(asha.userId());
        UUID planId = jdbc.queryForObject("SELECT id FROM premium_plans WHERE code = 'PREMIUM_1M'", UUID.class);
        long price = jdbc.queryForObject("SELECT price_minor FROM premium_plans WHERE id = ?", Long.class, planId);
        String orderId = "order_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
        jdbc.update("""
                INSERT INTO premium_subscriptions (user_id, plan_id, status, provider, provider_subscription_ref)
                VALUES (?, ?, 'PENDING_PAYMENT', 'RAZORPAY', ?)""", userId, planId, orderId);
        people.getAs(asha, "/api/v1/likes/received").andExpect(jsonPath("$.data.locked").value(true));

        // Wrong signature: rejected.
        webhook(paid(orderId, "pay_1", price), "deadbeef").andExpect(status().isUnauthorized());
        // Signed, but for the wrong amount: recorded as failed, not activated.
        webhook(paid(orderId, "pay_2", 100), null).andExpect(status().isOk());
        people.getAs(asha, "/api/v1/me/premium").andExpect(jsonPath("$.data.active").value(false));

        // Signed and correct, delivered twice: activated once.
        webhook(paid(orderId, "pay_3", price), null).andExpect(status().isOk());
        webhook(paid(orderId, "pay_3", price), null).andExpect(status().isOk());

        people.getAs(asha, "/api/v1/me/premium")
                .andExpect(jsonPath("$.data.active").value(true))
                .andExpect(jsonPath("$.data.entitlements.seeWhoLikesYou").value(true));
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM payment_transactions WHERE provider_txn_id = 'pay_3'", Integer.class)).isEqualTo(1);
        people.getAs(asha, "/api/v1/likes/received")
                .andExpect(jsonPath("$.data.locked").value(false))
                .andExpect(jsonPath("$.data.profiles", hasSize(1)));
        people.getAs(asha, "/api/v1/notifications").andExpect(jsonPath("$.data[0].type").value("SUBSCRIPTION_UPDATE"));
    }

    private static String paid(String orderId, String paymentId, long amount) {
        return """
                {"event": "payment.captured", "payload": {"payment": {"entity":
                  {"id": "%s", "order_id": "%s", "amount": %d, "currency": "INR", "status": "captured"}}}}"""
                .formatted(paymentId, orderId, amount);
    }

    private ResultActions webhook(String body, String signature) throws Exception {
        String sig = signature != null ? signature : hmac(body);
        return mvc.perform(post("/api/v1/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON)
                .header("X-Razorpay-Signature", sig).content(body));
    }

    private static String hmac(String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }
}
