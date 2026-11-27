package com.datingapp.admin;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.People;
import com.datingapp.support.People.Couple;
import com.datingapp.support.People.Spec;
import com.datingapp.support.RecordingOtpDelivery;
import com.datingapp.support.TestImages;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AdminApiIntegrationTest {

    private static final String ROOT_EMAIL = "root-admin@test.local";
    private static final String ROOT_PASSWORD = "root-admin-pass-1";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    private People people;
    private String root;

    @BeforeEach
    void setUp() throws Exception {
        people = new People(mvc, otp);
        root = login(ROOT_EMAIL, ROOT_PASSWORD);
    }

    // ---------------------------------------------------------------- authentication and roles

    @Test
    void adminAndUserTokensCannotBeSwapped() throws Exception {
        login(ROOT_EMAIL, "wrong-password-9", status().isUnauthorized());
        Session user = new AuthFlow(mvc, otp).newUser();

        mvc.perform(get("/api/v1/admin/dashboard").header(HttpHeaders.AUTHORIZATION, user.bearer()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + root))
                .andExpect(status().isUnauthorized());
        admin(get("/api/v1/admin/me"), root)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.role").value("SUPER_ADMIN"));
    }

    @Test
    void rolesLimitWhatEachAdminCanDo() throws Exception {
        String support = newAdmin("SUPPORT");
        String moderator = newAdmin("MODERATOR");
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN"));
        String action = "/api/v1/admin/users/" + ravi.userId() + "/actions";

        admin(get("/api/v1/admin/users?q=Ravi"), support).andExpect(status().isOk());
        adminJson(post(action), support, "{\"action\": \"WARN\", \"note\": \"Be kind\"}")
                .andExpect(status().isForbidden());
        admin(get("/api/v1/admin/plans"), moderator).andExpect(status().isForbidden());
        admin(get("/api/v1/admin/audit"), moderator).andExpect(status().isForbidden());
        adminJson(post(action), moderator, "{\"action\": \"BAN\", \"note\": \"Spam\"}")
                .andExpect(status().isForbidden());
        adminJson(post(action), moderator, "{\"action\": \"SUSPEND\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("note"));
        adminJson(post(action), root, "{\"action\": \"BAN\", \"note\": \"Spam\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.account.status").value("BANNED"));
    }

    @Test
    void disabledAdminsAreLockedOutImmediately() throws Exception {
        String moderator = newAdmin("MODERATOR");
        String id = JsonPath.read(admin(get("/api/v1/admin/me"), moderator).andReturn().getResponse()
                .getContentAsString(), "$.data.id");

        adminJson(put("/api/v1/admin/admins/" + id), root, "{\"role\": \"MODERATOR\", \"active\": false}")
                .andExpect(status().isOk());

        admin(get("/api/v1/admin/dashboard"), moderator).andExpect(status().isForbidden());
    }

    @Test
    void theLastSuperAdminCannotBeRemoved() throws Exception {
        String rootId = JsonPath.read(admin(get("/api/v1/admin/me"), root).andReturn().getResponse()
                .getContentAsString(), "$.data.id");
        adminJson(put("/api/v1/admin/admins/" + rootId), root, "{\"role\": \"MODERATOR\", \"active\": true}")
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- moderation

    @Test
    void suspendingSignsTheUserOutAndIsAudited() throws Exception {
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN"));

        adminJson(post("/api/v1/admin/users/" + ravi.userId() + "/actions"), root,
                "{\"action\": \"SUSPEND\", \"note\": \"Repeated harassment reports\"}")
                .andExpect(jsonPath("$.data.account.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.data.moderationHistory[0].action").value("SUSPEND"));

        new AuthFlow(mvc, otp).refresh(ravi.refreshToken()).andExpect(status().isUnauthorized());
        admin(get("/api/v1/admin/audit?action=USER_SUSPEND"), root)
                .andExpect(jsonPath("$.data.items[0].entityId").value(ravi.userId()))
                .andExpect(jsonPath("$.data.items[0].actorEmail").value(ROOT_EMAIL));

        adminJson(post("/api/v1/admin/users/" + ravi.userId() + "/actions"), root,
                "{\"action\": \"REINSTATE\", \"note\": \"Appeal accepted\"}")
                .andExpect(jsonPath("$.data.account.status").value("ACTIVE"));
    }

    @Test
    void selfiesAreReviewedByModerators() throws Exception {
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN"));
        mvc.perform(multipart("/api/v1/me/verification")
                        .file(new MockMultipartFile("selfie", "s.jpg", "image/jpeg", TestImages.jpeg(480, 640)))
                        .header(HttpHeaders.AUTHORIZATION, ravi.bearer()))
                .andExpect(status().isCreated());

        String queue = admin(get("/api/v1/admin/verifications?size=100"), root).andReturn().getResponse()
                .getContentAsString();
        String requestId = JsonPath.<java.util.List<String>>read(queue,
                "$.data.items[?(@.userId == '" + ravi.userId() + "')].requestId").getFirst();

        admin(get("/api/v1/admin/verifications/" + requestId + "/selfie"), root)
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG));
        adminJson(post("/api/v1/admin/verifications/" + requestId + "/decision"), root, "{\"approve\": false}")
                .andExpect(status().isBadRequest());
        adminJson(post("/api/v1/admin/verifications/" + requestId + "/decision"), root,
                "{\"approve\": false, \"reason\": \"Your face isn't clearly visible.\"}")
                .andExpect(jsonPath("$.data.status").value("REJECTED"));

        people.getAs(ravi, "/api/v1/me/verification")
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.rejectionReason").value("Your face isn't clearly visible."));
    }

    @Test
    void reportsMoveThroughTheQueue() throws Exception {
        Couple c = people.matchedCouple();
        String reportId = JsonPath.read(people.postJson(c.a(), "/api/v1/reports",
                        "{\"userId\": \"%s\", \"reason\": \"FAKE_PROFILE\"}".formatted(c.b().userId()))
                .andReturn().getResponse().getContentAsString(), "$.data.reportId");

        admin(get("/api/v1/admin/reports/" + reportId), root)
                .andExpect(jsonPath("$.data.status").value("OPEN"))
                .andExpect(jsonPath("$.data.reportedName").value("Ravi"));
        adminJson(post("/api/v1/admin/reports/" + reportId + "/assign"), root, "")
                .andExpect(jsonPath("$.data.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.data.assignedAdminEmail").value(ROOT_EMAIL));
        adminJson(post("/api/v1/admin/reports/" + reportId + "/close"), root,
                "{\"outcome\": \"DISMISSED\", \"note\": \"Profile looks genuine\"}")
                .andExpect(jsonPath("$.data.status").value("DISMISSED"));
        adminJson(post("/api/v1/admin/reports/" + reportId + "/close"), root, "{\"outcome\": \"RESOLVED\"}")
                .andExpect(status().isConflict());
    }

    @Test
    void rejectedPhotosAreHiddenFromOtherUsers() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        String photoId = JsonPath.read(people.getAs(ravi, "/api/v1/me/photos").andReturn().getResponse()
                .getContentAsString(), "$.data[0].id");

        adminJson(post("/api/v1/admin/photos/" + photoId + "/moderation"), root, "{\"status\": \"REJECTED\"}")
                .andExpect(status().isOk());

        people.getAs(asha, "/api/v1/discover").andExpect(jsonPath("$.data[0].photos", hasSize(0)));
        people.getAs(asha, "/api/v1/photos/" + photoId).andExpect(status().isNotFound());
        people.getAs(ravi, "/api/v1/me/photos").andExpect(jsonPath("$.data[0].moderationStatus").value("REJECTED"));
    }

    // ---------------------------------------------------------------- content, plans, dashboard

    @Test
    void contentAndPlansAreManagedHere() throws Exception {
        Session user = new AuthFlow(mvc, otp).newUser();
        String interest = adminJson(post("/api/v1/admin/content/interests"), root,
                "{\"name\": \"Pottery %s\", \"category\": \"Creative\", \"active\": true}".formatted(UUID.randomUUID()
                        .toString().substring(0, 6)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String name = JsonPath.read(interest, "$.data.name");
        people.getAs(user, "/api/v1/interests").andExpect(jsonPath("$.data[*].name", hasItem(name)));

        adminJson(post("/api/v1/admin/content/icebreakers"), root,
                "{\"text\": \"What's your hidden talent?\", \"category\": \"Fun\", \"active\": true}")
                .andExpect(status().isOk());

        String code = "TEST_" + UUID.randomUUID().toString().substring(0, 6).toUpperCase().replace("-", "");
        adminJson(post("/api/v1/admin/plans"), root, """
                {"code": "%s", "name": "Test plan", "priceMinor": 9900, "currency": "INR", "durationDays": 7,
                 "entitlements": {"unlimitedLikes": true}, "active": true, "sortOrder": 9}""".formatted(code))
                .andExpect(status().isOk());
        people.getAs(user, "/api/v1/premium/plans").andExpect(jsonPath("$.data[*].code", hasItem(code)));
    }

    @Test
    void promptsAreManagedHere() throws Exception {
        Session user = new AuthFlow(mvc, otp).newUser();
        String text = "My secret skill is %s…".formatted(UUID.randomUUID().toString().substring(0, 6));
        String saved = adminJson(post("/api/v1/admin/content/prompts"), root,
                "{\"text\": \"%s\", \"category\": \"Fun\", \"active\": true}".formatted(text))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(saved, "$.data.id");
        people.getAs(user, "/api/v1/prompts").andExpect(jsonPath("$.data[*].text", hasItem(text)));
        // Duplicates are refused; a support admin can't edit.
        adminJson(post("/api/v1/admin/content/prompts"), root,
                "{\"text\": \"%s\", \"active\": true}".formatted(text.toUpperCase())).andExpect(status().isBadRequest());
        adminJson(put("/api/v1/admin/content/prompts/" + id), newAdmin("SUPPORT"),
                "{\"text\": \"%s\", \"active\": false}".formatted(text)).andExpect(status().isForbidden());

        adminJson(put("/api/v1/admin/content/prompts/" + id), root,
                "{\"text\": \"%s\", \"active\": false}".formatted(text)).andExpect(status().isOk());
        people.getAs(user, "/api/v1/prompts").andExpect(jsonPath("$.data[*].text",
                org.hamcrest.Matchers.not(hasItem(text))));
    }

    @Test
    void accountsSendingHurtfulMessagesAreFlagged() throws Exception {
        Couple c = people.matchedCouple();
        for (int i = 0; i < 3; i++) {
            people.postJson(c.a(), "/api/v1/matches/" + c.matchId() + "/messages", """
                    {"clientMessageId": "%s", "type": "TEXT", "body": "shut up loser %d", "confirmed": true}"""
                    .formatted(UUID.randomUUID(), i)).andExpect(status().isCreated());
        }
        String flagged = admin(get("/api/v1/admin/flagged"), root).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        java.util.List<java.util.List<String>> reasons = JsonPath.read(flagged,
                "$.data[?(@.id == '%s')].reasons".formatted(c.a().userId()));
        org.assertj.core.api.Assertions.assertThat(reasons).hasSize(1);
        org.assertj.core.api.Assertions.assertThat(reasons.getFirst())
                .anyMatch(r -> r.startsWith("Sent 3 messages after"));
        // The other person is not flagged.
        org.assertj.core.api.Assertions.assertThat(JsonPath.<java.util.List<Object>>read(flagged,
                "$.data[?(@.id == '%s')]".formatted(c.b().userId()))).isEmpty();
        admin(get("/api/v1/admin/dashboard"), root)
                .andExpect(jsonPath("$.data.flaggedAccounts").value(greaterThanOrEqualTo(1)));
    }

    @Test
    void dashboardCountsAndUserSearch() throws Exception {
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN"));

        admin(get("/api/v1/admin/dashboard"), root)
                .andExpect(jsonPath("$.data.stats.totalUsers").value(greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.data.signupsLast14Days", hasSize(14)));
        admin(get("/api/v1/admin/users?q=" + ravi.userId()), root)
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.items[0].displayName").value("Ravi"));
        admin(get("/api/v1/admin/users/" + ravi.userId()), root)
                .andExpect(jsonPath("$.data.profile.city").value("Testville"))
                .andExpect(jsonPath("$.data.photos", hasSize(1)));
    }

    // ---------------------------------------------------------------- helpers

    private String login(String email, String password) throws Exception {
        return login(email, password, status().isOk());
    }

    private String login(String email, String password,
                         org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        String body = mvc.perform(post("/api/v1/admin/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\": \"%s\", \"password\": \"%s\"}".formatted(email, password)))
                .andExpect(expected).andReturn().getResponse().getContentAsString();
        return body.contains("accessToken") ? JsonPath.read(body, "$.data.accessToken") : null;
    }

    private String newAdmin(String role) throws Exception {
        String email = role.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8) + "@test.local";
        adminJson(post("/api/v1/admin/admins"), root, """
                {"email": "%s", "displayName": "Test %s", "role": "%s", "password": "admin-pass-42"}"""
                .formatted(email, role, role)).andExpect(status().isOk());
        return login(email, "admin-pass-42");
    }

    private ResultActions admin(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                                String token) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private ResultActions adminJson(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                                    String token, String json) throws Exception {
        return admin(request.contentType(MediaType.APPLICATION_JSON).content(json), token);
    }
}
