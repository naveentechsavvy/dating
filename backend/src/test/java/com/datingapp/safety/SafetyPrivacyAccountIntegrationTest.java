package com.datingapp.safety;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.dates.DateIdeasService;
import com.datingapp.support.AuthFlow;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.People;
import com.datingapp.support.People.Couple;
import com.datingapp.support.People.Spec;
import com.datingapp.support.RecordingOtpDelivery;
import com.datingapp.support.TestImages;
import com.datingapp.verification.VerificationService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Phase 6: block and report, privacy, verification, account lifecycle, date ideas and the free tier. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class SafetyPrivacyAccountIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private VerificationService verification;

    @Autowired
    private DateIdeasService dateIdeas;

    private People people;

    @BeforeEach
    void setUp() {
        people = new People(mvc, otp);
    }

    // ---------------------------------------------------------------- block and report

    @Test
    void blockingEndsTheMatchAndCanBeUndone() throws Exception {
        Couple c = people.matchedCouple();

        people.postJson(c.a(), "/api/v1/blocks", "{\"userId\": \"%s\"}".formatted(c.b().userId()))
                .andExpect(status().isOk());

        people.getAs(c.a(), "/api/v1/matches").andExpect(jsonPath("$.data", hasSize(0)));
        people.getAs(c.b(), "/api/v1/matches").andExpect(jsonPath("$.data", hasSize(0)));
        people.getAs(c.a(), "/api/v1/blocks")
                .andExpect(jsonPath("$.data[0].userId").value(c.b().userId()))
                .andExpect(jsonPath("$.data[0].displayName").value("Ravi"));

        mvc.perform(delete("/api/v1/blocks/" + c.b().userId()).header(HttpHeaders.AUTHORIZATION, c.a().bearer()))
                .andExpect(status().isOk());
        people.getAs(c.a(), "/api/v1/blocks").andExpect(jsonPath("$.data", hasSize(0)));
        people.postJson(c.a(), "/api/v1/blocks", "{\"userId\": \"%s\"}".formatted(c.a().userId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void reportsKeepEvidenceAndCanAlsoBlock() throws Exception {
        Couple c = people.matchedCouple();
        String body = people.sendText(c.b(), c.matchId(), UUID.randomUUID().toString(), "rude message")
                .andReturn().getResponse().getContentAsString();
        String messageId = JsonPath.read(body, "$.data.id");
        // Sent now, because the report below also blocks, which ends the conversation.
        String mine = people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "my own")
                .andReturn().getResponse().getContentAsString();

        String report = people.postJson(c.a(), "/api/v1/reports", """
                        {"userId": "%s", "messageId": "%s", "reason": "HARASSMENT", "details": "Rude", "alsoBlock": true}"""
                        .formatted(c.b().userId(), messageId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String reportId = JsonPath.read(report, "$.data.reportId");

        String evidence = jdbc.queryForObject("SELECT evidence_snapshot::text FROM reports WHERE id = ?",
                String.class, UUID.fromString(reportId));
        assertThat(evidence).contains("rude message").contains("Ravi");
        people.getAs(c.a(), "/api/v1/blocks").andExpect(jsonPath("$.data", hasSize(1)));

        // You can only report a message the reported person sent to you.
        people.postJson(c.a(), "/api/v1/reports", """
                        {"userId": "%s", "messageId": "%s", "reason": "SPAM_OR_SCAM"}"""
                        .formatted(c.b().userId(), JsonPath.read(mine, "$.data.id")))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- privacy

    @Test
    void privacySettingsHideTheProfileAndDetails() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));

        putJson(ravi, "/api/v1/me/privacy", "{\"visibility\": \"PUBLIC\", \"showAge\": false, \"showDistance\": false}")
                .andExpect(status().isOk());
        people.getAs(asha, "/api/v1/discover")
                .andExpect(jsonPath("$.data[0].userId").value(ravi.userId()))
                .andExpect(jsonPath("$.data[0].age").doesNotExist())
                .andExpect(jsonPath("$.data[0].distance").doesNotExist());

        String photoId = JsonPath.read(people.getAs(ravi, "/api/v1/me/photos").andReturn().getResponse()
                .getContentAsString(), "$.data[0].id");
        putJson(ravi, "/api/v1/me/photos/" + photoId + "/privacy", "{\"privacy\": \"MATCHES_ONLY\"}")
                .andExpect(jsonPath("$.data[0].privacy").value("MATCHES_ONLY"));
        people.getAs(asha, "/api/v1/discover").andExpect(jsonPath("$.data[0].photos", hasSize(0)));

        putJson(ravi, "/api/v1/me/privacy", "{\"visibility\": \"MATCHES_ONLY\", \"showAge\": true, \"showDistance\": true}")
                .andExpect(status().isOk());
        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        people.getAs(ravi, "/api/v1/me/privacy").andExpect(jsonPath("$.data.visibility").value("MATCHES_ONLY"));
    }

    // ---------------------------------------------------------------- verification

    @Test
    void selfieVerificationIsAManualReview() throws Exception {
        Session newcomer = new AuthFlow(mvc, otp).newUser();
        uploadSelfie(newcomer).andExpect(jsonPath("$.error.code").value("PROFILE_INCOMPLETE"));

        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        people.getAs(ravi, "/api/v1/me/verification")
                .andExpect(jsonPath("$.data.verified").value(false))
                .andExpect(jsonPath("$.data.status").doesNotExist());

        uploadSelfie(ravi).andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("PENDING"));
        uploadSelfie(ravi).andExpect(jsonPath("$.error.code").value("VERIFICATION_PENDING"));

        UUID requestId = verification.queue(VerificationService.Status.PENDING, 100, 0).stream()
                .filter(r -> r.userId().toString().equals(ravi.userId())).findFirst().orElseThrow().requestId();
        verification.decide(null, requestId, true, null);

        people.getAs(ravi, "/api/v1/me/verification")
                .andExpect(jsonPath("$.data.verified").value(true))
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
        people.getAs(asha, "/api/v1/discover").andExpect(jsonPath("$.data[0].verified").value(true));
        people.getAs(ravi, "/api/v1/notifications")
                .andExpect(jsonPath("$.data[0].type").value("VERIFICATION_UPDATE"));
        uploadSelfie(ravi).andExpect(jsonPath("$.error.code").value("ALREADY_VERIFIED"));
    }

    // ---------------------------------------------------------------- account lifecycle

    @Test
    void deactivatedAccountsAreHiddenUntilTheySignInAgain() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        String raviEmail = AuthFlow.uniqueEmail();
        Session ravi = createWithEmail(raviEmail, Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));

        people.postJson(ravi, "/api/v1/me/deactivate", "").andExpect(status().isOk());
        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        new AuthFlow(mvc, otp).refresh(ravi.refreshToken()).andExpect(status().isUnauthorized());

        new AuthFlow(mvc, otp).login(raviEmail, AuthFlow.PASSWORD).andExpect(status().isOk());
        assertThat(people.discoverIds(asha)).contains(ravi.userId());
    }

    @Test
    void deletingTheAccountRemovesItsDataAfterThePasswordIsConfirmed() throws Exception {
        Couple c = people.matchedCouple();
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "hello");
        String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class,
                UUID.fromString(c.a().userId()));

        people.postJson(c.a(), "/api/v1/me/delete", "{\"password\": \"wrong-password-1\"}")
                .andExpect(status().isUnauthorized());
        people.postJson(c.a(), "/api/v1/me/delete", "{\"password\": \"%s\"}".formatted(AuthFlow.PASSWORD))
                .andExpect(status().isOk());

        UUID id = UUID.fromString(c.a().userId());
        assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, id)).isEqualTo("DELETED");
        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id)).isNull();
        for (String table : List.of("user_profiles", "user_photos", "refresh_tokens", "swipes")) {
            String column = table.equals("swipes") ? "swiper_id" : "user_id";
            assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + column + " = ?",
                    Integer.class, id)).as(table).isZero();
        }
        people.getAs(c.b(), "/api/v1/matches").andExpect(jsonPath("$.data", hasSize(0)));
        new AuthFlow(mvc, otp).login(email, AuthFlow.PASSWORD).andExpect(status().isUnauthorized());
        // The email address can be used for a new account.
        new AuthFlow(mvc, otp).registerVerified(email);
    }

    @Test
    void exportContainsTheUsersOwnData() throws Exception {
        Couple c = people.matchedCouple();
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "exported message");

        people.getAs(c.a(), "/api/v1/me/export")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.account.id").value(c.a().userId()))
                .andExpect(jsonPath("$.data.profile.displayName").value("Asha"))
                .andExpect(jsonPath("$.data.interests", hasSize(3)))
                .andExpect(jsonPath("$.data.matches", hasSize(1)))
                .andExpect(jsonPath("$.data.messagesSent[0].body").value("exported message"))
                .andExpect(jsonPath("$.data.consents", hasSize(2)));
    }

    // ---------------------------------------------------------------- date ideas and premium

    @Test
    void dateIdeasComeFromTheViewersCityAndNeedAMatch() throws Exception {
        Couple c = people.matchedCouple();
        Session stranger = people.create(Spec.of("Meera", "WOMAN", "MAN").kmNorth(1));
        dateIdeas.save(null, null, "Filter coffee walk", "A relaxed first meet", DateIdeasService.Category.COFFEE,
                "Testville", "Corner Café", 1, null, null, true);
        dateIdeas.save(null, null, "Elsewhere", null, DateIdeasService.Category.FOOD, "Othertown", null, 2,
                null, null, true);

        people.getAs(c.a(), "/api/v1/matches/" + c.matchId() + "/date-ideas")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].title", org.hamcrest.Matchers.hasItem("Filter coffee walk")))
                .andExpect(jsonPath("$.data[*].title", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Elsewhere"))));
        people.getAs(stranger, "/api/v1/matches/" + c.matchId() + "/date-ideas").andExpect(status().isNotFound());
    }

    @Test
    void premiumShowsPlansButNeverFakesAPurchase() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        String body = people.getAs(asha, "/api/v1/premium/plans")
                .andExpect(jsonPath("$.data[*].code", org.hamcrest.Matchers.hasItems("PREMIUM_1M", "PREMIUM_3M")))
                .andExpect(jsonPath("$.data[0].currency").value("INR"))
                // V6 launch prices: ₹100 for 1 month, ₹260 for 3 months (in paise).
                .andExpect(jsonPath("$.data[?(@.code == 'PREMIUM_1M')].priceMinor", org.hamcrest.Matchers.contains(10000)))
                .andExpect(jsonPath("$.data[?(@.code == 'PREMIUM_3M')].priceMinor", org.hamcrest.Matchers.contains(26000)))
                .andReturn().getResponse().getContentAsString();
        people.getAs(asha, "/api/v1/me/premium")
                .andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.paymentsAvailable").value(false));

        // No payment provider is configured in this test context.
        people.postJson(asha, "/api/v1/premium/checkout", "{\"planId\": \"%s\"}".formatted(
                        (String) JsonPath.read(body, "$.data[0].id")))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("PAYMENTS_UNAVAILABLE"));
        // An unsigned webhook can't activate anything.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/webhooks/razorpay")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"event\": \"order.paid\"}"))
                .andExpect(status().isUnauthorized());
    }

    private Session createWithEmail(String email, Spec spec) throws Exception {
        // People.create makes its own account; here the email must be known, so register first and reuse.
        Session s = people.create(spec);
        jdbc.update("UPDATE users SET email = ? WHERE id = ?", email, UUID.fromString(s.userId()));
        return s;
    }

    private ResultActions putJson(Session s, String path, String json) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions uploadSelfie(Session s) throws Exception {
        return mvc.perform(multipart("/api/v1/me/verification")
                .file(new MockMultipartFile("selfie", "selfie.jpg", "image/jpeg", TestImages.jpeg(480, 640)))
                .header(HttpHeaders.AUTHORIZATION, s.bearer()));
    }
}
