package com.datingapp.explore;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.MutableClock;
import com.datingapp.support.People;
import com.datingapp.support.People.Couple;
import com.datingapp.support.People.Spec;
import com.datingapp.support.RecordingOtpDelivery;
import com.datingapp.support.TestImages;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Phase 9: prompts, Super Likes, likes with a comment, undo, boost, activity status, marriage as a goal,
 * hiding from contacts, photos in chat and the "may be hurtful" warning.
 */
@SpringBootTest(properties = "app.premium.likes-list-requires-premium=false")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class EngagementFeaturesIntegrationTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private MutableClock clock;

    private People people;

    @BeforeEach
    void setUp() {
        people = new People(mvc, otp);
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }

    // ---------------------------------------------------------------- prompts

    @Test
    void promptAnswersAppearOnTheProfileAndOnCards() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        List<Integer> prompts = promptIds(asha);

        // Four prompts, or the same one twice, are refused.
        putPrompts(asha, answers(prompts.subList(0, 4))).andExpect(status().isBadRequest());
        putPrompts(asha, answers(List.of(prompts.get(0), prompts.get(0)))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_PROMPT"));

        putPrompts(asha, answers(prompts.subList(0, 2))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.prompts", hasSize(2)))
                .andExpect(jsonPath("$.data.prompts[0].promptId").value(prompts.get(0)))
                .andExpect(jsonPath("$.data.prompts[0].answer").value("Answer 0"));

        people.getAs(ravi, "/api/v1/discover")
                .andExpect(jsonPath("$.data[0].userId").value(asha.userId()))
                .andExpect(jsonPath("$.data[0].prompts", hasSize(2)))
                .andExpect(jsonPath("$.data[0].prompts[1].answer").value("Answer 1"));

        // An empty list removes them.
        putPrompts(asha, "[]").andExpect(status().isOk()).andExpect(jsonPath("$.data.prompts", hasSize(0)));
    }

    // ---------------------------------------------------------------- likes: super likes and comments

    @Test
    void superLikesAreLimitedAndShownToThePersonLiked() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        Session sam = people.create(Spec.of("Sam", "MAN", "WOMAN").kmNorth(3));

        people.getAs(ravi, "/api/v1/me/perks").andExpect(jsonPath("$.data.superLikesLeft").value(1))
                .andExpect(jsonPath("$.data.canUndo").value(false));
        like(ravi, asha.userId(), "\"superLike\": true").andExpect(status().isOk());
        like(sam, asha.userId(), "").andExpect(status().isOk());
        people.getAs(ravi, "/api/v1/me/perks").andExpect(jsonPath("$.data.superLikesLeft").value(0));

        // Free accounts get one Super Like a day.
        Session tom = people.create(Spec.of("Tom", "WOMAN", "MAN").kmNorth(4));
        like(ravi, tom.userId(), "\"superLike\": true").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("DAILY_SUPER_LIKE_LIMIT"));

        // Asha sees Ravi's Super Like on his card, but not Sam's ordinary like.
        String feed = people.getAs(asha, "/api/v1/discover").andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<List<Boolean>>read(feed, "$.data[?(@.userId == '%s')].like.superLike"
                .formatted(ravi.userId()))).containsExactly(true);
        List<java.util.Map<String, Object>> samCard = JsonPath.read(feed, "$.data[?(@.userId == '%s')]"
                .formatted(sam.userId()));
        assertThat(samCard).hasSize(1);
        assertThat(samCard.getFirst().get("like")).isNull();
        // Super Likes come first in the Likes list.
        people.getAs(asha, "/api/v1/likes/received")
                .andExpect(jsonPath("$.data.profiles[0].userId").value(ravi.userId()))
                .andExpect(jsonPath("$.data.profiles[1].like.superLike").value(false));
        people.getAs(asha, "/api/v1/notifications").andExpect(jsonPath("$.data[*].title",
                hasItem("Someone Super Liked you")));
    }

    @Test
    void aCommentOnAPromptStartsTheConversation() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        List<Integer> prompts = promptIds(asha);
        putPrompts(asha, answers(prompts.subList(0, 1))).andExpect(status().isOk());

        // Only a like can carry a comment, and only about a prompt or photo that is on the profile.
        people.postJson(ravi, "/api/v1/swipes", """
                {"targetUserId": "%s", "action": "PASS", "comment": "hi"}""".formatted(asha.userId()))
                .andExpect(status().isBadRequest());
        like(ravi, asha.userId(), "\"promptId\": %d".formatted(prompts.get(1)))
                .andExpect(jsonPath("$.error.code").value("INVALID_LIKE_TARGET"));
        like(ravi, asha.userId(), "\"photoId\": \"%s\"".formatted(UUID.randomUUID()))
                .andExpect(jsonPath("$.error.code").value("INVALID_LIKE_TARGET"));

        like(ravi, asha.userId(), "\"promptId\": %d, \"comment\": \"  Same here!  \"".formatted(prompts.get(0)))
                .andExpect(status().isOk());
        // Asha sees the comment on Ravi's page, then likes back.
        people.getAs(asha, "/api/v1/users/" + ravi.userId())
                .andExpect(jsonPath("$.data.likedYou").value(true))
                .andExpect(jsonPath("$.data.profile.like.comment").value("Same here!"));
        String matchId = JsonPath.read(people.swipe(asha, ravi.userId(), "LIKE").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.data.matchId");

        people.getAs(asha, "/api/v1/matches/" + matchId + "/messages")
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].type").value("LIKE_COMMENT"))
                .andExpect(jsonPath("$.data[0].senderId").value(ravi.userId()))
                .andExpect(jsonPath("$.data[0].body").value("Same here!"))
                .andExpect(jsonPath("$.data[0].context").value(promptText(asha, prompts.get(0))));
    }

    // ---------------------------------------------------------------- Premium: undo and boost

    @Test
    void premiumCanUndoTheLastPass() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));
        Session sam = people.create(Spec.of("Sam", "MAN", "WOMAN").kmNorth(3));

        people.swipe(asha, ravi.userId(), "PASS").andExpect(status().isOk());
        people.postJson(asha, "/api/v1/swipes/undo", "{}").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("PREMIUM_REQUIRED"));

        givePremium(asha);
        people.postJson(asha, "/api/v1/swipes/undo", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.targetUserId").value(ravi.userId()));
        assertThat(people.discoverIds(asha)).contains(ravi.userId());
        // Nothing left to undo, and likes can't be undone.
        people.postJson(asha, "/api/v1/swipes/undo", "{}").andExpect(status().isConflict());
        people.swipe(asha, sam.userId(), "LIKE").andExpect(status().isOk());
        people.postJson(asha, "/api/v1/swipes/undo", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("NOTHING_TO_UNDO"));
    }

    @Test
    void boostPutsAPremiumProfileFirstOnceADay() throws Exception {
        Session viewer = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        // Far, with no shared interests: ranked last without a boost.
        Session far = people.create(Spec.of("Far", "MAN", "WOMAN").kmNorth(40).interestOffset(5).goal("FRIENDSHIP"));
        people.create(Spec.of("Near", "MAN", "WOMAN").kmNorth(1));
        assertThat(people.discoverIds(viewer).getLast()).isEqualTo(far.userId());

        people.postJson(far, "/api/v1/me/boost", "{}").andExpect(status().isForbidden());
        givePremium(far);
        people.postJson(far, "/api/v1/me/boost", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeUntil").exists());
        assertThat(people.discoverIds(viewer).getFirst()).isEqualTo(far.userId());
        people.postJson(far, "/api/v1/me/boost", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("BOOST_UNAVAILABLE"));

        // After 30 minutes the boost ends; after a day it can be used again.
        clock.advance(Duration.ofMinutes(31));
        assertThat(people.discoverIds(viewer).getLast()).isEqualTo(far.userId());
        clock.advance(Duration.ofHours(24));
        people.postJson(far, "/api/v1/me/boost", "{}").andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- profile facts

    @Test
    void activityIsShownUnlessHidden() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));

        people.getAs(asha, "/api/v1/discover").andExpect(jsonPath("$.data[0].activity").value("Active today"));

        mvc.perform(put("/api/v1/me/privacy").header(HttpHeaders.AUTHORIZATION, ravi.bearer())
                        .contentType("application/json").content("""
                                {"visibility": "PUBLIC", "showAge": true, "showDistance": true, "showActivity": false}"""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.showActivity").value(false));
        people.getAs(asha, "/api/v1/discover").andExpect(jsonPath("$.data[0].activity").doesNotExist());
    }

    @Test
    void marriageIsARelationshipGoal() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN").goal("MARRIAGE"));
        people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2).goal("MARRIAGE"));

        people.getAs(asha, "/api/v1/discover")
                .andExpect(jsonPath("$.data[0].relationshipGoal").value("MARRIAGE"))
                .andExpect(jsonPath("$.data[0].compatibility.reasons", hasItem("You're both looking for marriage")));
    }

    // ---------------------------------------------------------------- hide from contacts

    @Test
    void peopleInMyContactsDontSeeMeAndIDontSeeThem() throws Exception {
        String ashaPhone = randomIndianMobile();
        String raviPhone = randomIndianMobile();
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"), "+91" + ashaPhone);
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2), "+91" + raviPhone);
        assertThat(people.discoverIds(asha)).contains(ravi.userId());

        // Saved in Asha's address book without the country code, with spaces.
        String local = raviPhone.substring(0, 5) + " " + raviPhone.substring(5);
        mvc.perform(put("/api/v1/me/hidden-contacts").header(HttpHeaders.AUTHORIZATION, asha.bearer())
                        .contentType("application/json")
                        .content("{\"phoneNumbers\": [\"" + local + "\", \"not a number\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(true))
                .andExpect(jsonPath("$.data.count").value(1));
        assertThat(people.discoverIds(asha)).doesNotContain(ravi.userId());
        assertThat(people.discoverIds(ravi)).doesNotContain(asha.userId());
        // Only a keyed hash is stored, never the number.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM hidden_contacts WHERE user_id = ?::uuid "
                + "AND encode(phone_hash, 'escape') LIKE ?", Integer.class, asha.userId(), "%" + raviPhone + "%"))
                .isZero();

        mvc.perform(delete("/api/v1/me/hidden-contacts").header(HttpHeaders.AUTHORIZATION, asha.bearer()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.enabled").value(false));
        assertThat(people.discoverIds(asha)).contains(ravi.userId());
    }

    // ---------------------------------------------------------------- chat

    @Test
    void photosCanBeSentInChatAndOnlyTheCoupleCanOpenThem() throws Exception {
        Couple c = people.matchedCouple();
        Session stranger = people.create(Spec.of("Sam", "MAN", "WOMAN").kmNorth(5));

        String body = mvc.perform(multipart("/api/v1/matches/" + c.matchId() + "/messages/image")
                        .file(new MockMultipartFile("file", "p.png", "image/png", TestImages.png(300, 240)))
                        .param("clientMessageId", UUID.randomUUID().toString())
                        .header(HttpHeaders.AUTHORIZATION, c.a().bearer()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("IMAGE"))
                .andExpect(jsonPath("$.data.image.width").value(300))
                .andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.data.image.url");

        people.getAs(c.b(), url).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
        people.getAs(stranger, url).andExpect(status().isNotFound());
        // Not an image: refused.
        mvc.perform(multipart("/api/v1/matches/" + c.matchId() + "/messages/image")
                        .file(new MockMultipartFile("file", "x.png", "image/png", "not an image".getBytes()))
                        .param("clientMessageId", UUID.randomUUID().toString())
                        .header(HttpHeaders.AUTHORIZATION, c.a().bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hurtfulMessagesNeedConfirmationAndAreFlagged() throws Exception {
        Couple c = people.matchedCouple();
        String clientId = UUID.randomUUID().toString();

        people.sendText(c.a(), c.matchId(), clientId, "you are an idiot")
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.error.code").value("MESSAGE_NEEDS_CONFIRMATION"));
        // Words that merely contain a listed word are fine.
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "I saw a pigeon today")
                .andExpect(status().isCreated());

        people.postJson(c.a(), "/api/v1/matches/" + c.matchId() + "/messages", """
                {"clientMessageId": "%s", "type": "TEXT", "body": "you are an idiot", "confirmed": true}"""
                .formatted(clientId)).andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE client_message_id = ?::uuid AND flagged",
                Integer.class, clientId)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- helpers

    private org.springframework.test.web.servlet.ResultActions like(Session s, String target, String extras)
            throws Exception {
        return people.postJson(s, "/api/v1/swipes", """
                {"targetUserId": "%s", "action": "LIKE"%s}""".formatted(target, extras.isEmpty() ? "" : ", " + extras));
    }

    private List<Integer> promptIds(Session s) throws Exception {
        return JsonPath.read(people.getAs(s, "/api/v1/prompts").andReturn().getResponse().getContentAsString(),
                "$.data[*].id");
    }

    private String promptText(Session s, int id) throws Exception {
        List<String> texts = JsonPath.read(people.getAs(s, "/api/v1/prompts").andReturn().getResponse()
                .getContentAsString(), "$.data[?(@.id == %d)].text".formatted(id));
        return texts.getFirst();
    }

    private static String answers(List<Integer> ids) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            json.append(i == 0 ? "" : ",").append("{\"promptId\": ").append(ids.get(i))
                    .append(", \"answer\": \"Answer ").append(i).append("\"}");
        }
        return json.append("]").toString();
    }

    private org.springframework.test.web.servlet.ResultActions putPrompts(Session s, String answersJson)
            throws Exception {
        return mvc.perform(put("/api/v1/me/prompts").header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType("application/json").content("{\"answers\": " + answersJson + "}"));
    }

    private void givePremium(Session s) {
        jdbc.update("""
                INSERT INTO premium_subscriptions (user_id, plan_id, status, starts_at, ends_at, provider)
                SELECT ?::uuid, id, 'ACTIVE', now() - interval '1 day', now() + interval '30 days', 'TEST'
                  FROM premium_plans WHERE code = 'PREMIUM_1M'""", s.userId());
    }

    private static String randomIndianMobile() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }
}
