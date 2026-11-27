package com.datingapp.chat;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.AuthFlow.Session;
import com.datingapp.support.People;
import com.datingapp.support.People.Couple;
import com.datingapp.support.People.Spec;
import com.datingapp.support.RecordingOtpDelivery;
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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ChatApiIntegrationTest {

    /** The start of a real M4A file: a 24-byte "ftyp" box, then a little data. */
    private static final byte[] M4A = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'M', '4', 'A', ' ', 0, 0, 0, 0,
            'M', '4', 'A', ' ', 'i', 's', 'o', 'm', 1, 2, 3, 4};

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
    void matchedPeopleCanTalkAndRetriesAreNotDuplicated() throws Exception {
        Couple c = people.matchedCouple();
        String clientId = UUID.randomUUID().toString();

        String first = people.sendText(c.a(), c.matchId(), clientId, "  Hi Ravi!  ")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.body").value("Hi Ravi!"))
                .andExpect(jsonPath("$.data.type").value("TEXT"))
                .andReturn().getResponse().getContentAsString();
        // The app retries after a timeout: same message back, nothing new stored.
        people.sendText(c.a(), c.matchId(), clientId, "Hi Ravi!")
                .andExpect(jsonPath("$.data.id").value((String) JsonPath.read(first, "$.data.id")));
        people.sendText(c.b(), c.matchId(), UUID.randomUUID().toString(), "Hello Asha").andExpect(status().isCreated());

        people.getAs(c.b(), "/api/v1/matches/" + c.matchId() + "/messages")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].body").value("Hello Asha"))
                .andExpect(jsonPath("$.data[1].body").value("Hi Ravi!"));
    }

    @Test
    void outsidersBlockedAndUnmatchedPeopleCannotReadOrWrite() throws Exception {
        Couple c = people.matchedCouple();
        Session stranger = people.create(Spec.of("Meera", "WOMAN", "MAN").kmNorth(1));
        String path = "/api/v1/matches/" + c.matchId() + "/messages";

        people.getAs(stranger, path).andExpect(status().isNotFound());
        people.sendText(stranger, c.matchId(), UUID.randomUUID().toString(), "hi").andExpect(status().isNotFound());

        jdbc.update("INSERT INTO blocks (blocker_id, blocked_id) VALUES (?, ?)",
                UUID.fromString(c.b().userId()), UUID.fromString(c.a().userId()));
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "hi").andExpect(status().isNotFound());
        jdbc.update("DELETE FROM blocks WHERE blocker_id = ?", UUID.fromString(c.b().userId()));

        mvc.perform(delete("/api/v1/matches/" + c.matchId()).header(HttpHeaders.AUTHORIZATION, c.a().bearer()));
        people.getAs(c.b(), path).andExpect(status().isNotFound());
    }

    @Test
    void peopleCanReactToTheOtherPersonsMessages() throws Exception {
        Couple c = people.matchedCouple();
        String sent = people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "Coffee on Sunday?")
                .andReturn().getResponse().getContentAsString();
        String messageId = JsonPath.read(sent, "$.data.id");
        String path = "/api/v1/messages/" + messageId + "/reaction";

        react(c.b(), path, "❤️")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reactions", hasSize(1)))
                .andExpect(jsonPath("$.data.reactions[0].userId").value(c.b().userId()))
                .andExpect(jsonPath("$.data.reactions[0].emoji").value("❤️"));
        // Choosing another emoji replaces the first one.
        react(c.b(), path, "😂").andExpect(jsonPath("$.data.reactions", hasSize(1)))
                .andExpect(jsonPath("$.data.reactions[0].emoji").value("😂"));
        people.getAs(c.a(), "/api/v1/matches/" + c.matchId() + "/messages")
                .andExpect(jsonPath("$.data[0].reactions[0].emoji").value("😂"));

        // Only the listed emoji, only on the other person's messages.
        react(c.b(), path, "💩").andExpect(jsonPath("$.error.code").value("INVALID_REACTION"));
        react(c.a(), path, "❤️").andExpect(status().isBadRequest());

        mvc.perform(delete(path).header(HttpHeaders.AUTHORIZATION, c.b().bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reactions", hasSize(0)));
    }

    @Test
    void outsidersAndBlockedPeopleCannotReactOrSignalTyping() throws Exception {
        Couple c = people.matchedCouple();
        Session stranger = people.create(Spec.of("Meera", "WOMAN", "MAN").kmNorth(1));
        String sent = people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "Hi")
                .andReturn().getResponse().getContentAsString();
        String path = "/api/v1/messages/" + JsonPath.read(sent, "$.data.id") + "/reaction";
        String typing = "/api/v1/matches/" + c.matchId() + "/typing";

        react(stranger, path, "❤️").andExpect(status().isNotFound());
        people.postJson(stranger, typing, "{}").andExpect(status().isNotFound());
        people.postJson(c.b(), typing, "{}").andExpect(status().isOk());

        jdbc.update("INSERT INTO blocks (blocker_id, blocked_id) VALUES (?, ?)",
                UUID.fromString(c.a().userId()), UUID.fromString(c.b().userId()));
        react(c.b(), path, "❤️").andExpect(status().isNotFound());
        people.postJson(c.b(), typing, "{}").andExpect(status().isNotFound());
    }

    private ResultActions react(Session s, String path, String emoji) throws Exception {
        return mvc.perform(put(path).header(HttpHeaders.AUTHORIZATION, s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"emoji\": \"" + emoji + "\"}"));
    }

    @Test
    void emptyOrOverlongTextIsRejected() throws Exception {
        Couple c = people.matchedCouple();
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "   ")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("body"));
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "x".repeat(2001))
                .andExpect(status().isBadRequest());
    }

    @Test
    void icebreakersAreSuggestedAndSentByTheServerText() throws Exception {
        Couple c = people.matchedCouple();
        String body = people.getAs(c.a(), "/api/v1/icebreakers")
                .andExpect(jsonPath("$.data", hasSize(3)))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(body, "$.data[0].id");
        String text = JsonPath.read(body, "$.data[0].text");

        people.postJson(c.a(), "/api/v1/matches/" + c.matchId() + "/messages", """
                        {"clientMessageId": "%s", "type": "ICEBREAKER", "icebreakerId": "%s", "body": "ignored"}"""
                        .formatted(UUID.randomUUID(), id))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("ICEBREAKER"))
                .andExpect(jsonPath("$.data.body").value(text));
        people.postJson(c.a(), "/api/v1/matches/" + c.matchId() + "/messages", """
                        {"clientMessageId": "%s", "type": "ICEBREAKER", "icebreakerId": "%s"}"""
                        .formatted(UUID.randomUUID(), UUID.randomUUID()))
                .andExpect(jsonPath("$.error.code").value("INVALID_ICEBREAKER"));
    }

    @Test
    void voiceMessagesAreStoredAndOnlyParticipantsCanPlayThem() throws Exception {
        Couple c = people.matchedCouple();
        Session stranger = people.create(Spec.of("Meera", "WOMAN", "MAN").kmNorth(1));

        String body = sendVoice(c.a(), c.matchId(), M4A, 3200)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.type").value("VOICE"))
                .andExpect(jsonPath("$.data.audio.durationMs").value(3200))
                .andReturn().getResponse().getContentAsString();
        String audioUrl = JsonPath.read(body, "$.data.audio.url");

        people.getAs(c.b(), audioUrl)
                .andExpect(status().isOk())
                .andExpect(content().contentType("audio/mp4"))
                .andExpect(content().bytes(M4A));
        people.getAs(stranger, audioUrl).andExpect(status().isNotFound());

        sendVoice(c.a(), c.matchId(), "not audio at all".getBytes(), 1000)
                .andExpect(jsonPath("$.error.code").value("INVALID_AUDIO"));
        sendVoice(c.a(), c.matchId(), M4A, 121_000)
                .andExpect(jsonPath("$.error.code").value("INVALID_AUDIO"));
    }

    @Test
    void matchListShowsLastMessageAndUnreadUntilRead() throws Exception {
        Couple c = people.matchedCouple();
        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "Coffee this weekend?");

        people.getAs(c.b(), "/api/v1/matches")
                .andExpect(jsonPath("$.data[0].lastMessage.body").value("Coffee this weekend?"))
                .andExpect(jsonPath("$.data[0].unreadCount").value(1));

        people.postJson(c.b(), "/api/v1/matches/" + c.matchId() + "/read", "").andExpect(status().isOk());

        people.getAs(c.b(), "/api/v1/matches").andExpect(jsonPath("$.data[0].unreadCount").value(0));
        people.getAs(c.a(), "/api/v1/matches/" + c.matchId() + "/messages")
                .andExpect(jsonPath("$.data[0].readAt").exists());
    }

    @Test
    void historyIsPagedNewestFirst() throws Exception {
        Couple c = people.matchedCouple();
        for (String text : new String[]{"one", "two", "three"}) {
            people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), text);
            Thread.sleep(5);
        }
        String page = people.getAs(c.a(), "/api/v1/matches/" + c.matchId() + "/messages?limit=2")
                .andExpect(jsonPath("$.data[*].body", org.hamcrest.Matchers.contains("three", "two")))
                .andReturn().getResponse().getContentAsString();
        String oldest = JsonPath.read(page, "$.data[1].createdAt");

        people.getAs(c.a(), "/api/v1/matches/" + c.matchId() + "/messages?before=" + oldest)
                .andExpect(jsonPath("$.data[*].body", org.hamcrest.Matchers.contains("one")));
    }

    @Test
    void likesAndMatchesCreateNotifications() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        Session ravi = people.create(Spec.of("Ravi", "MAN", "WOMAN").kmNorth(2));

        people.swipe(asha, ravi.userId(), "LIKE");
        people.getAs(ravi, "/api/v1/notifications")
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].type").value("NEW_LIKE"))
                // Who liked is not revealed in the notification text.
                .andExpect(jsonPath("$.data[0].body").value("You have a new like."));

        people.swipe(ravi, asha.userId(), "LIKE");
        people.getAs(asha, "/api/v1/notifications")
                .andExpect(jsonPath("$.data[0].type").value("NEW_MATCH"))
                .andExpect(jsonPath("$.data[0].payload.matchId").exists());
        // Ravi's like back completed a match: Asha gets a match notification, not a like notification.
        people.getAs(asha, "/api/v1/notifications").andExpect(jsonPath("$.data", hasSize(1)));
        people.getAs(ravi, "/api/v1/notifications/unread-count").andExpect(jsonPath("$.data.count").value(2));

        people.postJson(ravi, "/api/v1/notifications/read-all", "").andExpect(status().isOk());
        people.getAs(ravi, "/api/v1/notifications/unread-count").andExpect(jsonPath("$.data.count").value(0));
    }

    @Test
    void deviceTokensCanBeRegisteredAndRemoved() throws Exception {
        Session asha = people.create(Spec.of("Asha", "WOMAN", "MAN"));
        String token = "fcm-token-" + UUID.randomUUID();

        people.postJson(asha, "/api/v1/me/devices", "{\"token\": \"%s\", \"platform\": \"ANDROID\"}".formatted(token))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM device_tokens WHERE token = ?", Integer.class, token))
                .isEqualTo(1);
        people.postJson(asha, "/api/v1/me/devices/remove", "{\"token\": \"%s\"}".formatted(token))
                .andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM device_tokens WHERE token = ?", Integer.class, token))
                .isZero();
    }

    private ResultActions sendVoice(Session s, String matchId, byte[] audio, int durationMs) throws Exception {
        return mvc.perform(multipart("/api/v1/matches/" + matchId + "/messages/voice")
                .file(new MockMultipartFile("file", "voice.m4a", "audio/mp4", audio))
                .param("clientMessageId", UUID.randomUUID().toString())
                .param("durationMs", String.valueOf(durationMs))
                .header(HttpHeaders.AUTHORIZATION, s.bearer()));
    }
}
