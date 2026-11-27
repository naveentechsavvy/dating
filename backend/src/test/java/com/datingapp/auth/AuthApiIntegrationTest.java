package com.datingapp.auth;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.MutableClock;
import com.datingapp.support.RecordingOtpDelivery;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthApiIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    @Autowired
    private MutableClock clock;

    @Autowired
    private JdbcTemplate jdbc;

    private AuthFlow auth;

    @BeforeEach
    void setUp() {
        auth = new AuthFlow(mvc, otp);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- registration

    @Test
    void registerVerifyAndAccessProtectedEndpoint() throws Exception {
        String email = AuthFlow.uniqueEmail();
        auth.register(email.toUpperCase(), AuthFlow.PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.channel").value("EMAIL"))
                .andExpect(jsonPath("$.data.maskedDestination").value("u***@example.com"))
                .andExpect(jsonPath("$.data.expiresAt").exists())
                .andExpect(jsonPath("$.data.resendAvailableAt").exists());

        Session session = auth.registerVerified(AuthFlow.uniqueEmail());

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(session.userId()))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.emailVerified").value(true));
    }

    @Test
    void registrationStoresHashesAndConsentsNeverPlainSecrets() throws Exception {
        String email = AuthFlow.uniqueEmail();
        Session session = auth.registerVerified(email);
        UUID userId = UUID.fromString(session.userId());

        String passwordHash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, userId);
        assertThat(passwordHash).startsWith("$2").doesNotContain(AuthFlow.PASSWORD);
        String tokenHash = jdbc.queryForObject("SELECT token_hash FROM refresh_tokens WHERE user_id = ?",
                String.class, userId);
        assertThat(tokenHash).hasSize(64).isNotEqualTo(session.refreshToken());
        Integer consents = jdbc.queryForObject(
                "SELECT count(*) FROM consents WHERE user_id = ? AND consent_type IN ('TERMS', 'PRIVACY_POLICY')",
                Integer.class, userId);
        assertThat(consents).isEqualTo(2);
    }

    @Test
    void phoneNumberIsNormalisedAndUsesMockSms() throws Exception {
        String digits = String.valueOf(1_000_000_000L + (long) (Math.random() * 8_999_999_999L));
        String formatted = "+91 " + digits.substring(0, 5) + " " + digits.substring(5);
        auth.register(formatted, AuthFlow.PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.channel").value("SMS"));
        assertThat(otp.lastCode("+91" + digits)).isPresent();
    }

    @Test
    void verifiedAccountCannotBeRegisteredAgain() throws Exception {
        String email = AuthFlow.uniqueEmail();
        auth.registerVerified(email);

        auth.register(email, AuthFlow.PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_ALREADY_EXISTS"));
    }

    @Test
    void weakPasswordAndMissingConsentAreRejected() throws Exception {
        auth.register(AuthFlow.uniqueEmail(), "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("password"));

        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("""
                        {"identifier": "%s", "password": "%s", "acceptTerms": false}"""
                        .formatted(AuthFlow.uniqueEmail(), AuthFlow.PASSWORD)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", hasItem("acceptTerms")));

        auth.register("not-an-email-or-phone", AuthFlow.PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("identifier"));
    }

    // ---------------------------------------------------------------- OTP rules

    @Test
    void wrongCodesAreLimitedAndTheLimitSurvivesFailedRequests() throws Exception {
        String email = AuthFlow.uniqueEmail();
        String challengeId = auth.registerAndGetChallenge(email);
        String correct = otp.requireLastCode(email);
        String wrong = correct.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < 4; i++) {
            auth.verifyRegistration(challengeId, wrong)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("OTP_INVALID"));
        }
        auth.verifyRegistration(challengeId, wrong)
                .andExpect(jsonPath("$.error.code").value("OTP_ATTEMPTS_EXCEEDED"));
        // Even the right code no longer works on this challenge.
        auth.verifyRegistration(challengeId, correct)
                .andExpect(jsonPath("$.error.code").value("OTP_ATTEMPTS_EXCEEDED"));
    }

    @Test
    void codeExpires() throws Exception {
        String email = AuthFlow.uniqueEmail();
        String challengeId = auth.registerAndGetChallenge(email);

        clock.advance(Duration.ofMinutes(11));

        auth.verifyRegistration(challengeId, otp.requireLastCode(email))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
    }

    @Test
    void resendHasCooldownAndInvalidatesThePreviousCode() throws Exception {
        String email = AuthFlow.uniqueEmail();
        String firstChallenge = auth.registerAndGetChallenge(email);
        String firstCode = otp.requireLastCode(email);

        resend(firstChallenge)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("OTP_RESEND_TOO_SOON"));

        clock.advance(Duration.ofSeconds(61));
        MvcResult resent = resend(firstChallenge)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.challengeId").value(not(firstChallenge)))
                .andReturn();
        String secondChallenge = JsonPath.read(resent.getResponse().getContentAsString(), "$.data.challengeId");

        auth.verifyRegistration(firstChallenge, firstCode)
                .andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
        auth.verifyRegistration(secondChallenge, otp.requireLastCode(email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("AUTHENTICATED"));
    }

    // ---------------------------------------------------------------- login

    @Test
    void loginSucceedsWithCorrectPasswordOnly() throws Exception {
        String email = AuthFlow.uniqueEmail();
        auth.registerVerified(email);

        auth.login(email, AuthFlow.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("AUTHENTICATED"))
                .andExpect(jsonPath("$.data.tokens.tokenType").value("Bearer"));

        auth.login(email, "wrong-password-1")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
        // Unknown accounts get exactly the same answer.
        auth.login(AuthFlow.uniqueEmail(), "wrong-password-1")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void unverifiedAccountGetsVerificationInsteadOfTokens() throws Exception {
        String email = AuthFlow.uniqueEmail();
        String challengeId = auth.registerAndGetChallenge(email);

        auth.login(email, AuthFlow.PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("VERIFICATION_REQUIRED"))
                .andExpect(jsonPath("$.data.tokens").doesNotExist())
                // Within the resend cooldown the code just sent is reused rather than failing.
                .andExpect(jsonPath("$.data.verification.challengeId").value(challengeId));
    }

    @Test
    void repeatedFailedLoginsAreThrottledPerAccount() throws Exception {
        String email = AuthFlow.uniqueEmail();
        auth.registerVerified(email);

        for (int i = 0; i < 10; i++) {
            auth.login(email, "wrong-password-1").andExpect(status().isUnauthorized());
        }
        auth.login(email, AuthFlow.PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void suspendedAccountCannotSignInOrRefresh() throws Exception {
        String email = AuthFlow.uniqueEmail();
        Session session = auth.registerVerified(email);
        jdbc.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", UUID.fromString(session.userId()));

        auth.login(email, AuthFlow.PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_SUSPENDED"));
        auth.refresh(session.refreshToken())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ACCOUNT_SUSPENDED"));
        // The access token issued before the suspension stops working immediately, not when it expires.
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- tokens

    @Test
    void refreshRotatesAndReuseRevokesTheWholeSession() throws Exception {
        Session original = auth.newUser();

        MvcResult refreshed = auth.refresh(original.refreshToken())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tokens.refreshToken").value(not(original.refreshToken())))
                .andReturn();
        Session rotated = AuthFlow.session(refreshed);

        // Replaying the old token looks like theft: it fails and kills the rotated token too.
        auth.refresh(original.refreshToken())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_REFRESH_TOKEN"));
        auth.refresh(rotated.refreshToken())
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        Session session = auth.newUser();

        mvc.perform(post("/api/v1/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\": \"%s\"}".formatted(session.refreshToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        auth.refresh(session.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    void invalidOrTamperedAccessTokensAreRejected() throws Exception {
        Session session = auth.newUser();
        String tampered = session.accessToken().substring(0, session.accessToken().length() - 4) + "abcd";

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- password reset

    @Test
    void passwordResetChangesPasswordAndSignsOutEverywhere() throws Exception {
        String email = AuthFlow.uniqueEmail();
        Session session = auth.registerVerified(email);

        String challengeId = forgot(email);
        String code = otp.requireLastCode(email);
        resetPassword(challengeId, code, "brand-new-pass-7")
                .andExpect(status().isOk());

        auth.refresh(session.refreshToken()).andExpect(status().isUnauthorized());
        auth.login(email, AuthFlow.PASSWORD).andExpect(status().isUnauthorized());
        auth.login(email, "brand-new-pass-7").andExpect(status().isOk());
        // The code is single-use.
        resetPassword(challengeId, code, "another-pass-8")
                .andExpect(jsonPath("$.error.code").value("OTP_EXPIRED"));
    }

    @Test
    void forgotPasswordDoesNotRevealWhetherAnAccountExists() throws Exception {
        String unknown = AuthFlow.uniqueEmail();

        String challengeId = forgot(unknown);

        assertThat(challengeId).isNotBlank();
        assertThat(otp.lastCode(unknown)).isEmpty();
        resetPassword(challengeId, "123456", "brand-new-pass-7")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("OTP_INVALID"));
    }

    @Test
    void resetRejectsWeakPasswordBeforeUsingTheCode() throws Exception {
        String email = AuthFlow.uniqueEmail();
        auth.registerVerified(email);
        String challengeId = forgot(email);
        String code = otp.requireLastCode(email);

        resetPassword(challengeId, code, "weak")
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("newPassword"));
        resetPassword(challengeId, code, "strong-enough-9")
                .andExpect(status().isOk());
    }

    private org.springframework.test.web.servlet.ResultActions resend(String challengeId) throws Exception {
        return mvc.perform(post("/api/v1/auth/otp/resend").contentType(MediaType.APPLICATION_JSON)
                .content("{\"challengeId\": \"%s\"}".formatted(challengeId)));
    }

    private String forgot(String identifier) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/password/forgot").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\": \"%s\"}".formatted(identifier)))
                .andExpect(status().isOk())
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data.challengeId");
    }

    private org.springframework.test.web.servlet.ResultActions resetPassword(String challengeId, String code,
                                                                            String newPassword) throws Exception {
        return mvc.perform(post("/api/v1/auth/password/reset").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"challengeId": "%s", "code": "%s", "newPassword": "%s"}"""
                        .formatted(challengeId, code, newPassword)));
    }
}
