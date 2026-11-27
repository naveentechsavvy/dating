package com.datingapp.notification;

import java.util.List;
import java.util.Map;

/** Sends a push notification to devices. */
public interface PushSender {

    /** Whether pushes are actually delivered (false when no provider is configured). */
    boolean enabled();

    /**
     * Sends to each token. Never throws for delivery problems.
     *
     * @return tokens the provider reported as no longer valid, which should be forgotten
     */
    List<String> send(List<String> tokens, String title, String body, Map<String, String> data);
}
