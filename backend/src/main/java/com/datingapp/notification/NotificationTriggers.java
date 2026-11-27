package com.datingapp.notification;

import com.datingapp.chat.ChatService;
import com.datingapp.matching.MatchingEvents;
import com.datingapp.matching.MatchingService;
import com.datingapp.matching.SwipeAction;
import com.datingapp.premium.PremiumService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * Turns domain events into notifications, after the triggering transaction commits (so nothing is sent for
 * a like or message that was rolled back). Texts never include message content or names, because push
 * notifications are visible on a locked screen.
 */
@Component
class NotificationTriggers {

    private static final Logger log = LoggerFactory.getLogger(NotificationTriggers.class);

    private final NotificationService notifications;
    private final MatchingService matching;

    NotificationTriggers(NotificationService notifications, MatchingService matching) {
        this.notifications = notifications;
        this.matching = matching;
    }

    @TransactionalEventListener
    void onMatch(MatchingEvents.MatchCreated event) {
        Map<String, String> payload = Map.of("matchId", event.matchId().toString());
        safely(() -> {
            notifications.notify(event.userA(), NotificationService.Type.NEW_MATCH, "It's a match!",
                    "You have a new match. Say hello!", payload);
            notifications.notify(event.userB(), NotificationService.Type.NEW_MATCH, "It's a match!",
                    "You have a new match. Say hello!", payload);
        });
    }

    @TransactionalEventListener
    void onSwipe(MatchingEvents.SwipeRecorded event) {
        // A like that completed a match is announced as a match instead.
        if (event.action() != SwipeAction.LIKE || matching.activeMatchId(event.swiperId(), event.targetId()).isPresent()) {
            return;
        }
        String title = event.superLike() ? "Someone Super Liked you" : "Someone likes you";
        String body = event.superLike() ? "They really want to meet you. Find them in Discover."
                : event.commented() ? "You have a new like with a comment." : "You have a new like.";
        safely(() -> notifications.notify(event.targetId(), NotificationService.Type.NEW_LIKE, title, body,
                Map.of()));
    }

    @TransactionalEventListener
    void onPremium(PremiumService.SubscriptionActivated event) {
        safely(() -> notifications.notify(event.userId(), NotificationService.Type.SUBSCRIPTION_UPDATE,
                "Premium is active", "Thanks! " + event.planName() + " is active.", Map.of()));
    }

    @TransactionalEventListener
    void onMessage(ChatService.MessageSent event) {
        safely(() -> notifications.pushOnly(event.recipientId(), "New message", "You have a new message.",
                Map.of("type", NotificationService.Type.NEW_MESSAGE.name()),
                Map.of("matchId", event.matchId().toString())));
    }

    @TransactionalEventListener
    void onReaction(ChatService.ReactionAdded event) {
        safely(() -> notifications.pushOnly(event.recipientId(), "New reaction",
                "Your match reacted " + event.emoji() + " to your message.",
                Map.of("type", NotificationService.Type.NEW_MESSAGE.name()),
                Map.of("matchId", event.matchId().toString())));
    }

    /** The user action already succeeded; a notification failure must not surface as an error. */
    private static void safely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("Failed to send a notification", e);
        }
    }
}
