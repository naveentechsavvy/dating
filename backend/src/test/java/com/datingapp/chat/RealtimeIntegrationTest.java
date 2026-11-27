package com.datingapp.chat;

import com.datingapp.TestcontainersConfiguration;
import com.datingapp.support.People;
import com.datingapp.support.People.Couple;
import com.datingapp.support.RecordingOtpDelivery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Live delivery over STOMP/WebSocket against a real server port. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class RealtimeIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private RecordingOtpDelivery otp;

    private WebSocketStompClient stomp;

    @BeforeEach
    void setUp() {
        stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setMessageConverter(new JacksonJsonMessageConverter());
    }

    @AfterEach
    void tearDown() {
        stomp.stop();
    }

    @Test
    @SuppressWarnings("unchecked")
    void newMessagesArriveLiveForTheRecipient() throws Exception {
        People people = new People(mvc, otp);
        Couple c = people.matchedCouple();
        BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();

        StompSession session = connect(c.b().accessToken());
        session.subscribe("/user/queue/events", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Map<String, Object>) payload);
            }
        });
        Thread.sleep(300); // let the subscription register

        people.sendText(c.a(), c.matchId(), UUID.randomUUID().toString(), "Are you there?");

        Map<String, Object> event = received.poll(5, TimeUnit.SECONDS);
        assertThat(event).isNotNull();
        assertThat(event.get("type")).isEqualTo("MESSAGE");
        assertThat(((Map<String, Object>) event.get("data")).get("body")).isEqualTo("Are you there?");
        session.disconnect();
    }

    @Test
    @SuppressWarnings("unchecked")
    void typingAndReactionsArriveLive() throws Exception {
        People people = new People(mvc, otp);
        Couple c = people.matchedCouple();
        String sent = people.sendText(c.b(), c.matchId(), UUID.randomUUID().toString(), "Hey")
                .andReturn().getResponse().getContentAsString();
        String messageId = com.jayway.jsonpath.JsonPath.read(sent, "$.data.id");
        BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();

        StompSession session = connect(c.b().accessToken());
        session.subscribe("/user/queue/events", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Map<String, Object>) payload);
            }
        });
        Thread.sleep(300);

        people.postJson(c.a(), "/api/v1/matches/" + c.matchId() + "/typing", "{}");
        Map<String, Object> typing = received.poll(5, TimeUnit.SECONDS);
        assertThat(typing).isNotNull();
        assertThat(typing.get("type")).isEqualTo("TYPING");
        assertThat(((Map<String, Object>) typing.get("data")).get("userId")).isEqualTo(c.a().userId());

        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/v1/messages/" + messageId + "/reaction")
                .header("Authorization", c.a().bearer())
                .contentType("application/json").content("{\"emoji\": \"❤️\"}"));
        Map<String, Object> reaction = received.poll(5, TimeUnit.SECONDS);
        assertThat(reaction).isNotNull();
        assertThat(reaction.get("type")).isEqualTo("REACTION");
        assertThat(((Map<String, Object>) reaction.get("data")).get("emoji")).isEqualTo("❤️");
        assertThat(((Map<String, Object>) reaction.get("data")).get("messageId")).isEqualTo(messageId);
        session.disconnect();
    }

    @Test
    void connectionsWithoutAValidTokenAreRefused() {
        assertThatThrownBy(() -> connect("not-a-token")).isNotNull();
    }

    private StompSession connect(String accessToken) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + accessToken);
        return stomp.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connectHeaders,
                new StompSessionHandlerAdapter() { }).get(5, TimeUnit.SECONDS);
    }
}
