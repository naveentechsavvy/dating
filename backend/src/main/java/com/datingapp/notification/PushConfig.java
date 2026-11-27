package com.datingapp.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Map;

/**
 * Push delivery. With {@code FCM_SERVICE_ACCOUNT_FILE} set, notifications are pushed through Firebase Cloud
 * Messaging. Without it, push is <strong>off</strong>: notifications are still stored and delivered live to
 * open apps over the WebSocket, and nothing pretends to have been pushed.
 */
@Configuration
class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    @Bean
    PushSender pushSender(@Value("${app.push.fcm.service-account-file:}") String serviceAccountFile,
                          JsonMapper json, Clock clock) {
        if (serviceAccountFile.isBlank()) {
            log.info("Push notifications are off: FCM_SERVICE_ACCOUNT_FILE is not set");
            return new PushSender() {
                @Override
                public boolean enabled() {
                    return false;
                }

                @Override
                public List<String> send(List<String> tokens, String title, String body, Map<String, String> data) {
                    return List.of();
                }
            };
        }
        FcmPushSender sender = new FcmPushSender(Path.of(serviceAccountFile), RestClient.create(), json, clock);
        log.info("Push notifications are on: Firebase project {}", sender.projectId());
        return sender;
    }
}
