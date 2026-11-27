package com.datingapp.support;

import com.datingapp.support.AuthFlow.Session;
import com.jayway.jsonpath.JsonPath;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Creates users with complete profiles through the real API. Each instance picks a random "home" far from
 * other tests' users, so discovery results only contain the people a test created.
 */
public class People {

    private final MockMvc mvc;
    private final AuthFlow auth;
    private final double homeLat;
    private final double homeLon;
    private List<Integer> interestIds;

    public People(MockMvc mvc, RecordingOtpDelivery otp) {
        this.mvc = mvc;
        this.auth = new AuthFlow(mvc, otp);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        // Two decimals, like stored locations, so distances are predictable.
        this.homeLat = Math.round(r.nextDouble(-55, 55) * 100) / 100.0;
        this.homeLon = Math.round(r.nextDouble(-170, 170) * 100) / 100.0;
    }

    /** What a test user looks like and wants. Defaults: 28-year-old, 2 km from home, open to ages 18-60. */
    public record Spec(String name, String gender, List<String> interestedIn, int age, double kmNorth,
                       int interestOffset, String goal, int minAge, int maxAge, int maxDistanceKm) {

        public static Spec of(String name, String gender, String... interestedIn) {
            return new Spec(name, gender, List.of(interestedIn), 28, 0, 0, "LONG_TERM", 18, 60, 50);
        }

        public Spec age(int value) {
            return new Spec(name, gender, interestedIn, value, kmNorth, interestOffset, goal, minAge, maxAge,
                    maxDistanceKm);
        }

        public Spec kmNorth(double value) {
            return new Spec(name, gender, interestedIn, age, value, interestOffset, goal, minAge, maxAge,
                    maxDistanceKm);
        }

        /** Shifts the chosen interests so they overlap less with other people's. */
        public Spec interestOffset(int value) {
            return new Spec(name, gender, interestedIn, age, kmNorth, value, goal, minAge, maxAge, maxDistanceKm);
        }

        public Spec goal(String value) {
            return new Spec(name, gender, interestedIn, age, kmNorth, interestOffset, value, minAge, maxAge,
                    maxDistanceKm);
        }

        public Spec ages(int min, int max) {
            return new Spec(name, gender, interestedIn, age, kmNorth, interestOffset, goal, min, max,
                    maxDistanceKm);
        }
    }

    public Session create(Spec spec) throws Exception {
        return create(spec, AuthFlow.uniqueEmail());
    }

    /** Like {@link #create(Spec)}, signing up with this email address or phone number. */
    public Session create(Spec spec, String identifier) throws Exception {
        Session s = auth.registerVerified(identifier);
        ok(put("/api/v1/me/profile", s, """
                {"displayName": "%s", "birthDate": "%s", "gender": "%s", "relationshipGoal": "%s"}"""
                .formatted(spec.name(), LocalDate.now().minusYears(spec.age()).minusDays(10), spec.gender(),
                        spec.goal())));
        // 1 degree of latitude is about 111 km.
        double lat = homeLat + spec.kmNorth() / 111.0;
        ok(put("/api/v1/me/location", s, """
                {"latitude": %s, "longitude": %s, "city": "Testville"}""".formatted(lat, homeLon)));
        List<Integer> ids = interestIds(s);
        int o = spec.interestOffset();
        ok(put("/api/v1/me/interests", s, "{\"interestIds\": " + ids.subList(o, o + 3) + "}"));
        ok(put("/api/v1/me/preferences", s, """
                {"minAge": %d, "maxAge": %d, "maxDistanceKm": %d, "interestedIn": %s, "relationshipGoals": []}"""
                .formatted(spec.minAge(), spec.maxAge(), spec.maxDistanceKm(),
                        spec.interestedIn().stream().map(g -> "\"" + g + "\"").toList())));
        mvc.perform(multipart("/api/v1/me/photos")
                        .file(new MockMultipartFile("file", "p.png", "image/png", TestImages.png(240, 240)))
                        .header(HttpHeaders.AUTHORIZATION, s.bearer()))
                .andExpect(status().isCreated());
        return s;
    }

    public ResultActions swipe(Session s, String targetUserId, String action) throws Exception {
        return mvc.perform(post("/api/v1/swipes").header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"targetUserId\": \"%s\", \"action\": \"%s\"}".formatted(targetUserId, action)));
    }

    /** Two people who liked each other. */
    public record Couple(Session a, Session b, String matchId) {
    }

    public Couple matchedCouple() throws Exception {
        Session a = create(Spec.of("Asha", "WOMAN", "MAN"));
        Session b = create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        swipe(a, b.userId(), "LIKE").andExpect(status().isOk());
        String body = swipe(b, a.userId(), "LIKE").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return new Couple(a, b, JsonPath.read(body, "$.data.matchId"));
    }

    public ResultActions postJson(Session s, String path, String json) throws Exception {
        return mvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    public ResultActions sendText(Session s, String matchId, String clientId, String text) throws Exception {
        return postJson(s, "/api/v1/matches/" + matchId + "/messages",
                "{\"clientMessageId\": \"%s\", \"type\": \"TEXT\", \"body\": \"%s\"}".formatted(clientId, text));
    }

    public ResultActions getAs(Session s, String path) throws Exception {
        return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, s.bearer()));
    }

    /** User ids in a discover response, in order. */
    public List<String> discoverIds(Session s) throws Exception {
        String body = getAs(s, "/api/v1/discover").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data[*].userId");
    }

    private List<Integer> interestIds(Session s) throws Exception {
        if (interestIds == null) {
            String body = getAs(s, "/api/v1/interests").andReturn().getResponse().getContentAsString();
            interestIds = JsonPath.read(body, "$.data[*].id");
        }
        return interestIds;
    }

    private void ok(org.springframework.test.web.servlet.RequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isOk());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder put(
            String path, Session s, String json) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(path)
                .header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json);
    }
}
