package com.datingapp.chat;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import com.datingapp.common.ratelimit.RateLimiter;
import com.datingapp.common.realtime.UserEvents;
import com.datingapp.matching.MatchingEvents;
import com.datingapp.media.ImageSanitizer;
import com.datingapp.media.ObjectStorage;
import org.springframework.context.event.EventListener;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Conversations between matched people. Only the two people in an active match can read or write, and
 * never if either has blocked the other. Sends are idempotent per {@code clientMessageId}, so the app can
 * safely retry after a network error.
 */
@Service
public class ChatService {

    static final int MAX_PAGE = 50;
    static final int MAX_TEXT = 2000;
    private static final int MESSAGES_PER_MINUTE = 30;

    private final ChatRepository repository;
    private final ObjectStorage storage;
    private final AudioValidator audioValidator;
    private final ImageSanitizer imageSanitizer;
    private final OffensiveLanguage offensive;
    private final RateLimiter rateLimiter;
    private final UserEvents userEvents;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ChatService(ChatRepository repository, ObjectStorage storage, AudioValidator audioValidator,
                ImageSanitizer imageSanitizer, OffensiveLanguage offensive, RateLimiter rateLimiter,
                UserEvents userEvents, ApplicationEventPublisher events, Clock clock) {
        this.repository = repository;
        this.storage = storage;
        this.audioValidator = audioValidator;
        this.imageSanitizer = imageSanitizer;
        this.offensive = offensive;
        this.rateLimiter = rateLimiter;
        this.userEvents = userEvents;
        this.events = events;
        this.clock = clock;
    }

    public record AudioInfo(String url, int durationMs) {
    }

    public record ImageInfo(String url, Integer width, Integer height) {
    }

    /**
     * A message. {@code audio} is set for VOICE, {@code image} for IMAGE. LIKE_COMMENT is a comment sent with a
     * like before the match; {@code context} is then the prompt it replied to (or null).
     */
    public record MessageView(UUID id, UUID matchId, UUID senderId, String type, String body, UUID icebreakerId,
                              UUID clientMessageId, AudioInfo audio, ImageInfo image, String context,
                              Instant createdAt, Instant readAt, List<Reaction> reactions) {

        static MessageView from(ChatRepository.MessageRow r) {
            return from(r, List.of());
        }

        static MessageView from(ChatRepository.MessageRow r, List<ChatRepository.ReactionRow> reactions) {
            AudioInfo audio = "VOICE".equals(r.type()) && r.durationMs() != null
                    ? new AudioInfo("/api/v1/messages/" + r.id() + "/audio", r.durationMs()) : null;
            ImageInfo image = "IMAGE".equals(r.type())
                    ? new ImageInfo("/api/v1/messages/" + r.id() + "/image", r.width(), r.height()) : null;
            return new MessageView(r.id(), r.matchId(), r.senderId(), r.type(), r.body(), r.icebreakerId(),
                    r.clientMessageId(), audio, image, r.context(), r.createdAt(), r.readAt(),
                    reactions.stream().map(x -> new Reaction(x.userId(), x.emoji())).toList());
        }
    }

    /** The emoji someone left on a message. */
    public record Reaction(UUID userId, String emoji) {
    }

    /** Live event: {@code emoji} is null when the reaction was removed. */
    public record ReactionUpdate(UUID matchId, UUID messageId, UUID userId, String emoji) {
    }

    /** Live event: the other person is typing in this conversation. */
    public record Typing(UUID matchId, UUID userId) {
    }

    /** Published when someone reacts to a message (not when they remove a reaction), for notifications. */
    public record ReactionAdded(UUID messageId, UUID matchId, UUID reactorId, UUID recipientId, String emoji) {
    }

    /** The reactions people can choose from. */
    public static final List<String> REACTIONS = List.of("❤️", "😂", "😮", "😢", "👍", "🔥");
    private static final int TYPING_SIGNALS_PER_MINUTE = 40;

    public record ReadReceipt(UUID matchId, UUID readerId, Instant readAt) {
    }

    public record ConversationSummary(MessageView lastMessage, int unreadCount) {
    }

    public record Icebreaker(UUID id, String text, String category) {
    }

    /** Published after a message is stored, for notifications. */
    public record MessageSent(UUID messageId, UUID matchId, UUID senderId, UUID recipientId, String type) {
    }

    @Transactional(readOnly = true)
    public List<MessageView> history(UUID userId, UUID matchId, Instant before, int limit) {
        requireOther(matchId, userId);
        List<ChatRepository.MessageRow> rows = repository.page(matchId, before, Math.clamp(limit, 1, MAX_PAGE));
        Map<UUID, List<ChatRepository.ReactionRow>> reactions =
                repository.reactions(rows.stream().map(ChatRepository.MessageRow::id).toList());
        return rows.stream().map(r -> MessageView.from(r, reactions.getOrDefault(r.id(), List.of()))).toList();
    }

    /**
     * Leaves an emoji on one of the other person's messages, replacing any earlier reaction. Both people (and
     * the reactor's other devices) see it live.
     */
    @Transactional
    public MessageView react(UUID userId, UUID messageId, String emoji) {
        if (emoji == null || !REACTIONS.contains(emoji)) {
            throw new ApiException(ErrorCode.INVALID_REACTION);
        }
        ChatRepository.MessageRow message = repository.findById(messageId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        UUID other = requireOther(message.matchId(), userId);
        if (message.senderId().equals(userId)) {
            throw new ValidationException(new ApiError.FieldViolation("messageId",
                    "You can react to the other person's messages."));
        }
        boolean changed = !repository.reaction(messageId, userId).map(emoji::equals).orElse(false);
        if (changed) {
            repository.saveReaction(messageId, userId, emoji, clock.instant());
            events.publishEvent(new ReactionAdded(messageId, message.matchId(), userId, other, emoji));
            announceReaction(new ReactionUpdate(message.matchId(), messageId, userId, emoji), other);
        }
        return withReactions(message);
    }

    /** Removes the person's reaction from a message, if they left one. */
    @Transactional
    public MessageView removeReaction(UUID userId, UUID messageId) {
        ChatRepository.MessageRow message = repository.findById(messageId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        UUID other = requireOther(message.matchId(), userId);
        if (repository.deleteReaction(messageId, userId)) {
            announceReaction(new ReactionUpdate(message.matchId(), messageId, userId, null), other);
        }
        return withReactions(message);
    }

    /**
     * Tells the other person "typing…". Nothing is stored; the app shows it for a few seconds unless another
     * signal or the message arrives. Limited so a client can't flood the other person.
     */
    @Transactional(readOnly = true)
    public void typing(UUID userId, UUID matchId) {
        UUID other = requireOther(matchId, userId);
        rateLimiter.consume("chat-typing", userId.toString(), TYPING_SIGNALS_PER_MINUTE, Duration.ofMinutes(1));
        userEvents.send(other, UserEvents.Type.TYPING, new Typing(matchId, userId));
    }

    private MessageView withReactions(ChatRepository.MessageRow message) {
        return MessageView.from(message, repository.reactions(List.of(message.id())).getOrDefault(message.id(), List.of()));
    }

    private void announceReaction(ReactionUpdate update, UUID other) {
        afterCommit(() -> {
            userEvents.send(other, UserEvents.Type.REACTION, update);
            userEvents.send(update.userId(), UserEvents.Type.REACTION, update);
        });
    }

    /**
     * Sends a text message. A message that looks hurtful is refused with MESSAGE_NEEDS_CONFIRMATION until the
     * sender confirms ({@code confirmed}); it is then sent and flagged for the moderators' rules.
     */
    @Transactional
    public MessageView sendText(UUID senderId, UUID matchId, UUID clientMessageId, String body, boolean confirmed) {
        String text = body == null ? "" : body.strip();
        if (text.isEmpty() || text.length() > MAX_TEXT) {
            throw new ValidationException(new ApiError.FieldViolation("body",
                    "Write a message of up to " + MAX_TEXT + " characters."));
        }
        boolean hurtful = offensive.isLikelyHurtful(text);
        if (hurtful && !confirmed) {
            requireOther(matchId, senderId); // reveal nothing about conversations the sender isn't in
            throw new ApiException(ErrorCode.MESSAGE_NEEDS_CONFIRMATION);
        }
        return store(senderId, matchId, clientMessageId, "TEXT", text, null, null, hurtful);
    }

    /** Sends one of the suggested questions; the server fills in the question text. */
    @Transactional
    public MessageView sendIcebreaker(UUID senderId, UUID matchId, UUID clientMessageId, UUID icebreakerId) {
        String text = repository.activeIcebreakerText(icebreakerId)
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_ICEBREAKER));
        return store(senderId, matchId, clientMessageId, "ICEBREAKER", text, icebreakerId, null, false);
    }

    /**
     * Stores a voice message. The file type is checked from its content. {@code durationMs} comes from the
     * recording app (the server does not decode audio), and is limited to 2 minutes.
     */
    @Transactional
    public MessageView sendVoice(UUID senderId, UUID matchId, UUID clientMessageId, byte[] audio, int durationMs) {
        AudioValidator.Audio checked = audioValidator.validate(audio, durationMs);
        return store(senderId, matchId, clientMessageId, "VOICE", null, null,
                new Attachment("voice", checked.bytes(), checked.contentType(), checked.extension(),
                        checked.durationMs(), null, null), false);
    }

    /**
     * Sends a photo. Like profile photos, it is re-encoded as a JPEG with all metadata (including GPS
     * location) removed, so only the picture itself is shared.
     */
    @Transactional
    public MessageView sendImage(UUID senderId, UUID matchId, UUID clientMessageId, byte[] image) {
        requireOther(matchId, senderId); // check access before the (costly) image processing
        ImageSanitizer.SanitizedImage clean = imageSanitizer.sanitize(image);
        return store(senderId, matchId, clientMessageId, "IMAGE", null, null,
                new Attachment("chat-images", clean.bytes(), ImageSanitizer.OUTPUT_CONTENT_TYPE, ".jpg", null,
                        clean.width(), clean.height()), false);
    }

    /**
     * When two people match, the comments they sent with their likes start the conversation, in the order
     * they were sent. Runs inside the swipe transaction, so the match and its first messages commit together.
     */
    @EventListener
    void onMatch(MatchingEvents.MatchCreated event) {
        Instant now = clock.instant();
        for (MatchingEvents.LikeNote note : event.notes()) {
            repository.insertMessage(UUID.randomUUID(), event.matchId(), note.fromUserId(), "LIKE_COMMENT",
                    note.comment(), null, UUID.randomUUID(), now, false, note.prompt());
            now = now.plusMillis(1); // keeps their order stable
        }
        if (!event.notes().isEmpty()) {
            repository.touchMatch(event.matchId(), now);
        }
    }

    /** Marks the other person's messages as read and tells them, live. */
    @Transactional
    public void markRead(UUID readerId, UUID matchId) {
        UUID other = requireOther(matchId, readerId);
        Instant now = clock.instant();
        if (repository.markRead(matchId, readerId, now) > 0) {
            afterCommit(() -> userEvents.send(other, UserEvents.Type.READ, new ReadReceipt(matchId, readerId, now)));
        }
    }

    @Transactional(readOnly = true)
    public byte[] audio(UUID userId, UUID messageId) {
        return attachment(userId, messageId, "VOICE");
    }

    @Transactional(readOnly = true)
    public byte[] image(UUID userId, UUID messageId) {
        return attachment(userId, messageId, "IMAGE");
    }

    /** A message's file, for the two people in the conversation only. */
    private byte[] attachment(UUID userId, UUID messageId, String type) {
        ChatRepository.MessageRow message = repository.findById(messageId)
                .filter(m -> type.equals(m.type()))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        requireOther(message.matchId(), userId);
        String key = repository.attachmentKey(messageId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        return storage.get(key);
    }

    @Transactional(readOnly = true)
    public List<Icebreaker> icebreakers() {
        return repository.randomIcebreakers(3).stream()
                .map(i -> new Icebreaker(i.id(), i.text(), i.category())).toList();
    }

    public record IcebreakerAdmin(UUID id, String text, String category, boolean active) {
    }

    @Transactional(readOnly = true)
    public List<IcebreakerAdmin> allIcebreakers() {
        return repository.allIcebreakers().stream()
                .map(r -> new IcebreakerAdmin(r.id(), r.text(), r.category(), r.active())).toList();
    }

    /** Creates ({@code id} null) or updates a question. Inactive questions are no longer suggested. */
    @Transactional
    public IcebreakerAdmin saveIcebreaker(UUID id, String text, String category, boolean active, UUID adminId) {
        String clean = text == null ? "" : text.strip();
        if (clean.isEmpty() || clean.length() > 300) {
            throw new ValidationException(new ApiError.FieldViolation("text", "Write a question of up to 300 characters."));
        }
        String cat = category == null || category.isBlank() ? null : category.strip();
        UUID savedId = id;
        if (id == null) {
            savedId = repository.insertIcebreaker(clean, cat, active, adminId);
        } else if (!repository.updateIcebreaker(id, clean, cat, active)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return new IcebreakerAdmin(savedId, clean, cat, active);
    }

    /** For the match list: last message and unread count per conversation. */
    @Transactional(readOnly = true)
    public Map<UUID, ConversationSummary> summaries(UUID userId, Collection<UUID> matchIds) {
        return repository.summaries(userId, matchIds).entrySet().stream().collect(Collectors.toMap(
                Map.Entry::getKey,
                e -> new ConversationSummary(MessageView.from(e.getValue().lastMessage()), e.getValue().unread())));
    }

    /** A file stored with a message: under {@code folder/matchId/messageId.ext}. */
    private record Attachment(String folder, byte[] bytes, String contentType, String extension, Integer durationMs,
                              Integer width, Integer height) {
    }

    private MessageView store(UUID senderId, UUID matchId, UUID clientMessageId, String type, String body,
                              UUID icebreakerId, Attachment attachment, boolean flagged) {
        UUID recipient = requireOther(matchId, senderId);
        // A retry of a message that was already stored returns the original, without sending it twice.
        var existing = repository.findBySenderAndClientId(senderId, clientMessageId);
        if (existing.isPresent()) {
            if (!existing.get().matchId().equals(matchId)) {
                throw new ValidationException(new ApiError.FieldViolation("clientMessageId",
                        "This id was already used for another conversation."));
            }
            return withReactions(existing.get());
        }
        rateLimiter.consume("chat-send", senderId.toString(), MESSAGES_PER_MINUTE, Duration.ofMinutes(1));

        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        if (!repository.insertMessage(id, matchId, senderId, type, body, icebreakerId, clientMessageId, now,
                flagged, null)) {
            // Lost a race with a concurrent retry of the same message.
            return MessageView.from(repository.findBySenderAndClientId(senderId, clientMessageId).orElseThrow());
        }
        if (attachment != null) {
            String key = attachment.folder() + "/" + matchId + "/" + id + attachment.extension();
            storage.put(key, attachment.bytes(), attachment.contentType());
            repository.insertAttachment(id, key, attachment.contentType(), attachment.bytes().length,
                    attachment.durationMs(), attachment.width(), attachment.height());
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        storage.deleteQuietly(key);
                    }
                }
            });
        }
        repository.touchMatch(matchId, now);
        MessageView view = MessageView.from(repository.findById(id).orElseThrow());
        events.publishEvent(new MessageSent(id, matchId, senderId, recipient, type));
        afterCommit(() -> {
            userEvents.send(recipient, UserEvents.Type.MESSAGE, view);
            userEvents.send(senderId, UserEvents.Type.MESSAGE, view); // the sender's other devices
        });
        return view;
    }

    private UUID requireOther(UUID matchId, UUID userId) {
        return repository.otherParticipant(matchId, userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
