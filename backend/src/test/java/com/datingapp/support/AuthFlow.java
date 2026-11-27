package com.datingapp.support;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Drives the real sign-up API in tests. */
public class AuthFlow {

    public static final String PASSWORD = "correct-horse-42";

    private final MockMvc mvc;
    private final RecordingOtpDelivery otp;

    public AuthFlow(MockMvc mvc, RecordingOtpDelivery otp) {
        this.mvc = mvc;
        this.otp = otp;
    }

    public record Session(String userId, String accessToken, String refreshToken) {

        public String bearer() {
            return "Bearer " + accessToken;
        }
    }

    public static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    public ResultActions register(String identifier, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"identifier": "%s", "password": "%s", "acceptTerms": true}""".formatted(identifier, password)));
    }

    public String registerAndGetChallenge(String identifier) throws Exception {
        MvcResult result = register(identifier, PASSWORD).andExpect(status().isCreated()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data.challengeId");
    }

    public ResultActions verifyRegistration(String challengeId, String code) throws Exception {
        return mvc.perform(post("/api/v1/auth/register/verify").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"challengeId": "%s", "code": "%s"}""".formatted(challengeId, code)));
    }

    public Session registerVerified(String email) throws Exception {
        String challengeId = registerAndGetChallenge(email);
        MvcResult result = verifyRegistration(challengeId, otp.requireLastCode(email))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("AUTHENTICATED"))
                .andReturn();
        return session(result);
    }

    public Session newUser() throws Exception {
        return registerVerified(uniqueEmail());
    }

    public ResultActions login(String identifier, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"identifier": "%s", "password": "%s"}""".formatted(identifier, password)));
    }

    public ResultActions refresh(String refreshToken) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"refreshToken": "%s"}""".formatted(refreshToken)));
    }

    public static Session session(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        return new Session(JsonPath.read(body, "$.data.userId"), JsonPath.read(body, "$.data.tokens.accessToken"),
                JsonPath.read(body, "$.data.tokens.refreshToken"));
    }
}
