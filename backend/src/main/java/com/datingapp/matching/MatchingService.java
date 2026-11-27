package com.datingapp.matching;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import com.datingapp.matching.MatchingRepository.LikeExtras;
import com.datingapp.media.PhotoService;
import com.datingapp.premium.PremiumService;
import com.datingapp.profile.ProfileService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Likes, passes and matches. A match is created when two people like each other. Every rule is enforced
 * here, not in the app: you can't swipe on yourself, on someone you can't see (blocked, hidden, inactive),
 * or on the same person twice.
 *
 * <p>A like can be a Super Like (limited per day) and can carry a comment about one of the person's photos
 * or prompt answers. Comments become the first messages of the conversation once the two match.
 */
@Service
public class MatchingService {

    static final int MAX_COMMENT = 300;

    private final MatchingRepository repository;
    private final VisibilityPolicy visibility;
    private final ApplicationEventPublisher events;
    private final PremiumService premium;
    private final PhotoService photos;
    private final ProfileService profiles;
    private final Clock clock;
    private final int freeDailySuperLikes;
    private final int premiumDailySuperLikes;

    MatchingService(MatchingRepository repository, VisibilityPolicy visibility, ApplicationEventPublisher events,
                    PremiumService premium, PhotoService photos, ProfileService profiles, Clock clock,
                    @Value("${app.premium.free-daily-super-likes:1}") int freeDailySuperLikes,
                    @Value("${app.premium.premium-daily-super-likes:5}") int premiumDailySuperLikes) {
        this.repository = repository;
        this.visibility = visibility;
        this.events = events;
        this.premium = premium;
        this.photos = photos;
        this.profiles = profiles;
        this.clock = clock;
        this.freeDailySuperLikes = freeDailySuperLikes;
        this.premiumDailySuperLikes = premiumDailySuperLikes;
    }

    public record SwipeResult(SwipeAction action, boolean matched, UUID matchId) {
    }

    public record MatchSummary(UUID matchId, UUID otherUserId, Instant matchedAt) {
    }

    /** What a like can carry besides itself. {@code photoId} and {@code promptId} are mutually exclusive. */
    public record LikeOptions(boolean superLike, String comment, UUID photoId, Long promptId) {

        public static final LikeOptions NONE = new LikeOptions(false, null, null, null);
    }

    /** A like waiting for an answer. {@code context}: what it was about ("Liked your photo"), or null. */
    public record ReceivedLike(UUID fromUserId, boolean superLike, String comment, String context) {
    }

    public record SuperLikes(int left, int perDay) {
    }

    @Transactional
    public SwipeResult swipe(UUID viewerId, UUID targetId, SwipeAction action) {
        return swipe(viewerId, targetId, action, LikeOptions.NONE);
    }

    @Transactional
    public SwipeResult swipe(UUID viewerId, UUID targetId, SwipeAction action, LikeOptions options) {
        if (viewerId.equals(targetId)) {
            throw new ValidationException(new ApiError.FieldViolation("targetUserId", "You can't like yourself."));
        }
        if (!visibility.hasCompleteProfile(viewerId)) {
            throw new ApiException(ErrorCode.PROFILE_INCOMPLETE);
        }
        if (!visibility.canView(viewerId, targetId)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        LikeExtras extras = action == SwipeAction.LIKE ? extras(targetId, options) : LikeExtras.NONE;
        if (action == SwipeAction.PASS && options != null && !LikeOptions.NONE.equals(options)) {
            throw new ValidationException(new ApiError.FieldViolation("action",
                    "Only a like can be a Super Like or carry a comment."));
        }
        repository.lockPair(viewerId, targetId);
        if (repository.swipeExists(viewerId, targetId)) {
            throw new ApiException(ErrorCode.ALREADY_SWIPED);
        }
        Instant now = clock.instant();
        Instant startOfDay = now.truncatedTo(ChronoUnit.DAYS);
        if (action == SwipeAction.LIKE && !premium.has(viewerId, PremiumService.Entitlement.UNLIMITED_LIKES)
                && repository.countLikesSince(viewerId, startOfDay) >= premium.freeDailyLikes()) {
            throw new ApiException(ErrorCode.DAILY_LIKE_LIMIT);
        }
        if (extras.superLike()
                && repository.countSuperLikesSince(viewerId, startOfDay) >= superLikesPerDay(viewerId)) {
            throw new ApiException(ErrorCode.DAILY_SUPER_LIKE_LIMIT);
        }
        repository.insertSwipe(viewerId, targetId, action, extras, now);
        events.publishEvent(new MatchingEvents.SwipeRecorded(viewerId, targetId, action, extras.superLike(),
                extras.comment() != null || extras.photoId() != null || extras.promptId() != null));

        if (action == SwipeAction.LIKE && repository.hasLiked(targetId, viewerId)) {
            Optional<UUID> created = repository.createMatch(viewerId, targetId, now);
            created.ifPresent(id -> events.publishEvent(new MatchingEvents.MatchCreated(id, viewerId, targetId,
                    repository.likeNotes(viewerId, targetId))));
            UUID matchId = created.or(() -> repository.activeMatchId(viewerId, targetId)).orElse(null);
            return new SwipeResult(action, matchId != null, matchId);
        }
        return new SwipeResult(action, false, null);
    }

    /**
     * Takes back the user's most recent answer if it was a pass (Premium). Likes can't be undone: the other
     * person may already have been told. Returns the person who can be shown again.
     */
    @Transactional
    public UUID undoLastPass(UUID viewerId) {
        if (!premium.has(viewerId, PremiumService.Entitlement.UNDO)) {
            throw new ApiException(ErrorCode.PREMIUM_REQUIRED);
        }
        MatchingRepository.LastSwipe last = repository.lockLastSwipe(viewerId)
                .filter(s -> s.action() == SwipeAction.PASS)
                .orElseThrow(() -> new ApiException(ErrorCode.NOTHING_TO_UNDO));
        repository.deletePass(viewerId, last.targetId());
        events.publishEvent(new MatchingEvents.SwipeUndone(viewerId, last.targetId()));
        return last.targetId();
    }

    @Transactional(readOnly = true)
    public SuperLikes superLikes(UUID userId) {
        int perDay = superLikesPerDay(userId);
        int used = repository.countSuperLikesSince(userId, clock.instant().truncatedTo(ChronoUnit.DAYS));
        return new SuperLikes(Math.max(0, perDay - used), perDay);
    }

    /** Ends a match. Neither person will be shown to the other again. */
    @Transactional
    public void unmatch(UUID userId, UUID matchId) {
        if (!repository.unmatch(matchId, userId, clock.instant())) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
    }

    /** Ends the pair's active match, if any (used when one blocks the other). */
    @Transactional
    public void endMatchBetween(UUID endedBy, UUID other) {
        repository.activeMatchId(endedBy, other)
                .ifPresent(matchId -> repository.unmatch(matchId, endedBy, clock.instant()));
    }

    @Transactional(readOnly = true)
    public List<MatchSummary> activeMatches(UUID userId) {
        return repository.activeMatches(userId).stream()
                .map(r -> new MatchSummary(r.matchId(), r.otherUserId(), r.matchedAt())).toList();
    }

    /** Likes waiting for the user's answer: Super Likes first, then newest first. */
    @Transactional(readOnly = true)
    public List<ReceivedLike> pendingLikesReceived(UUID userId) {
        return repository.pendingLikesReceived(userId).stream()
                .map(r -> new ReceivedLike(r.fromUserId(), r.superLike(), r.comment(), r.context())).toList();
    }

    /** Of {@code candidates}, the people who super liked the user. */
    @Transactional(readOnly = true)
    public Set<UUID> superLikersAmong(UUID userId, Collection<UUID> candidates) {
        return Set.copyOf(repository.superLikersAmong(userId, candidates));
    }

    /** The other person in an active match the user belongs to. */
    @Transactional(readOnly = true)
    public Optional<UUID> otherParticipant(UUID matchId, UUID userId) {
        return repository.otherInActiveMatch(matchId, userId);
    }

    @Transactional(readOnly = true)
    public Optional<UUID> activeMatchId(UUID a, UUID b) {
        return repository.activeMatchId(a, b);
    }

    private int superLikesPerDay(UUID userId) {
        return premium.isActive(userId) ? premiumDailySuperLikes : freeDailySuperLikes;
    }

    /** Checks a like's extras: the comment's length, and that the photo or prompt is on the target's profile. */
    private LikeExtras extras(UUID targetId, LikeOptions options) {
        if (options == null) {
            return LikeExtras.NONE;
        }
        String comment = options.comment() == null ? null : options.comment().strip();
        if (comment != null && comment.isEmpty()) {
            comment = null;
        }
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw new ValidationException(new ApiError.FieldViolation("comment",
                    "Write a comment of up to " + MAX_COMMENT + " characters."));
        }
        if (options.photoId() != null && options.promptId() != null) {
            throw new ValidationException(new ApiError.FieldViolation("photoId",
                    "A like can be about one photo or one prompt, not both."));
        }
        if (options.photoId() != null && photos.shareablePhotos(List.of(targetId), Set.of())
                .getOrDefault(targetId, List.of()).stream().noneMatch(p -> p.id().equals(options.photoId()))) {
            throw new ApiException(ErrorCode.INVALID_LIKE_TARGET);
        }
        if (options.promptId() != null && !profiles.showsPrompt(targetId, options.promptId())) {
            throw new ApiException(ErrorCode.INVALID_LIKE_TARGET);
        }
        return new LikeExtras(options.superLike(), comment, options.photoId(), options.promptId());
    }
}
