package com.datingapp.matching;

import java.util.List;
import java.util.UUID;

/** Events published inside the swipe transaction, for other modules (recommendations, notifications, chat). */
public final class MatchingEvents {

    private MatchingEvents() {
    }

    /** {@code commented}: the like came with a message, or was about a specific photo or prompt. */
    public record SwipeRecorded(UUID swiperId, UUID targetId, SwipeAction action, boolean superLike,
                                boolean commented) {
    }

    /**
     * A like's comment, turned into a message at the start of the conversation when the match is created.
     * {@code prompt}: the prompt it replied to, or null.
     */
    public record LikeNote(UUID fromUserId, String comment, String prompt) {
    }

    public record MatchCreated(UUID matchId, UUID userA, UUID userB, List<LikeNote> notes) {
    }

    /** A pass was taken back (Premium "undo"); the person can be shown again. */
    public record SwipeUndone(UUID swiperId, UUID targetId) {
    }
}
