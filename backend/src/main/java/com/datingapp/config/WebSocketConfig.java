package com.datingapp.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import com.datingapp.user.UserService;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

import java.security.Principal;
import java.util.UUID;

/**
 * STOMP over WebSocket at {@code /ws}, used only to push events from server to client
 * (all writes go through the REST API, which validates and stores them).
 *
 * <ul>
 *   <li>CONNECT must carry {@code Authorization: Bearer <access token>}; the session's user is the token
 *       subject. Connections without a valid token are refused.</li>
 *   <li>Clients may only SUBSCRIBE to their own {@code /user/queue/...} destinations and may not SEND.</li>
 * </ul>
 * The in-memory broker suits a single backend instance; several instances need a shared broker relay.
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebSocketConfig.class);

    private final JwtDecoder jwtDecoder;
    private final CorsProperties cors;
    private final UserService users;

    public WebSocketConfig(JwtDecoder jwtDecoder, CorsProperties cors, @Lazy UserService users) {
        this.jwtDecoder = jwtDecoder;
        this.cors = cors;
        this.users = users;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Browsers are limited to the configured origins; native apps send no Origin header.
        registry.addEndpoint("/ws").setAllowedOrigins(cors.allowedOrigins().toArray(String[]::new));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        ThreadPoolTaskScheduler heartbeat = new ThreadPoolTaskScheduler();
        heartbeat.setPoolSize(1);
        heartbeat.setThreadNamePrefix("ws-heartbeat-");
        heartbeat.initialize();
        registry.enableSimpleBroker("/queue").setHeartbeatValue(new long[]{10_000, 10_000})
                .setTaskScheduler(heartbeat);
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null || accessor.getCommand() == null) {
                    return message;
                }
                switch (accessor.getCommand()) {
                    case CONNECT -> accessor.setUser(authenticate(accessor));
                    case SUBSCRIBE -> {
                        String destination = accessor.getDestination();
                        if (accessor.getUser() == null || destination == null
                                || !destination.startsWith("/user/queue/")) {
                            throw new MessageDeliveryException("Subscribing to this destination is not allowed");
                        }
                    }
                    case SEND -> throw new MessageDeliveryException("Use the REST API to send messages");
                    default -> {
                        // DISCONNECT, UNSUBSCRIBE, ACK... need no checks.
                    }
                }
                return message;
            }
        });
    }

    private Principal authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            throw new MessageDeliveryException("Missing access token");
        }
        try {
            String userId = jwtDecoder.decode(header.substring(7)).getSubject();
            if (!users.mayUseApi(UUID.fromString(userId))) {
                throw new MessageDeliveryException("This account can't connect");
            }
            return () -> userId;
        } catch (JwtException e) {
            log.debug("WebSocket CONNECT with an invalid token: {}", e.getMessage());
            throw new MessageDeliveryException("Invalid access token");
        }
    }
}
