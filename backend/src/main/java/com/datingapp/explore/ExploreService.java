package com.datingapp.explore;

import com.datingapp.chat.ChatService;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.explore.CandidateRepository.CandidateRow;
import com.datingapp.explore.CandidateRepository.Viewer;
import com.datingapp.explore.ExploreDtos.Compatibility;
import com.datingapp.explore.ExploreDtos.DailyPicks;
import com.datingapp.explore.ExploreDtos.InterestTag;
import com.datingapp.explore.ExploreDtos.LikesReceived;
import com.datingapp.explore.ExploreDtos.MatchItem;
import com.datingapp.explore.ExploreDtos.ProfileCard;
import com.datingapp.explore.ExploreDtos.ProfileView;
import com.datingapp.matching.MatchingEvents;
import com.datingapp.matching.MatchingService;
import com.datingapp.matching.VisibilityPolicy;
import com.datingapp.media.PhotoService;
import com.datingapp.premium.PremiumService;
import com.datingapp.profile.ProfileDtos;
import com.datingapp.profile.ProfileService;
import com.datingapp.media.PhotoService.PhotoView;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Everything that shows other people: the discover feed, daily picks, likes received, matches and profile
 * pages. Who may be shown is decided in SQL ({@link CandidateRepository}) and by {@link VisibilityPolicy};
 * this service ranks and assembles the cards.
 */
@Service
public class ExploreService {

    static final int MAX_FEED_SIZE = 50;
    static final int DAILY_PICKS = 10;
    // How many nearby candidates are scored before ranking. Bigger means better ranking but more work.
    private static final int CANDIDATE_POOL = 200;

    private final CandidateRepository candidates;
    private final DailyRecommendationRepository daily;
    private final MatchingService matching;
    private final VisibilityPolicy visibility;
    private final PhotoService photos;
    private final ChatService chat;
    private final PremiumService premium;
    private final ProfileService profiles;
    private final JsonMapper json;
    private final Clock clock;

    ExploreService(CandidateRepository candidates, DailyRecommendationRepository daily, MatchingService matching,
                   VisibilityPolicy visibility, PhotoService photos, ChatService chat, PremiumService premium,
                   ProfileService profiles, JsonMapper json, Clock clock) {
        this.candidates = candidates;
        this.daily = daily;
        this.matching = matching;
        this.visibility = visibility;
        this.photos = photos;
        this.chat = chat;
        this.premium = premium;
        this.profiles = profiles;
        this.json = json;
        this.clock = clock;
    }

    /** People to swipe on, best compatibility first. */
    @Transactional(readOnly = true)
    public List<ProfileCard> discover(UUID viewerId, int limit) {
        Viewer viewer = requireCompleteViewer(viewerId);
        return rankedCandidates(viewer).stream().limit(Math.clamp(limit, 1, MAX_FEED_SIZE)).toList();
    }

    /**
     * Today's top picks. They are chosen on the first request of the (UTC) day and stored, so they stay the
     * same all day; people the viewer has answered, or who are no longer visible, drop out.
     */
    @Transactional
    public DailyPicks dailyPicks(UUID viewerId) {
        Viewer viewer = requireCompleteViewer(viewerId);
        LocalDate today = LocalDate.now(clock);
        if (!daily.existsFor(viewerId, today)) {
            List<ProfileCard> best = rankedCandidates(viewer).stream().limit(DAILY_PICKS).toList();
            for (int rank = 0; rank < best.size(); rank++) {
                ProfileCard card = best.get(rank);
                daily.insert(viewerId, card.userId(), today, rank + 1, card.compatibility().score(),
                        json.writeValueAsString(card.compatibility().reasons()));
            }
        }
        List<UUID> open = daily.openPicks(viewerId, today);
        Map<UUID, CandidateRow> rows = candidates.findByIds(viewerId, open, true);
        List<ProfileCard> cards = assemble(viewer, open.stream().map(rows::get).filter(r -> r != null).toList(),
                Set.of(), superLikesReceived(viewerId));
        return new DailyPicks(today, cards);
    }

    /**
     * People who liked the viewer and are waiting for an answer, newest first. Unless the viewer has the
     * "see who likes you" entitlement (and the setting requires it), only the count is returned: the server
     * never sends the profiles, so the app can't be tricked into showing them.
     */
    @Transactional(readOnly = true)
    public LikesReceived likesReceived(UUID viewerId) {
        Viewer viewer = viewer(viewerId);
        List<MatchingService.ReceivedLike> likes = matching.pendingLikesReceived(viewerId);
        List<UUID> ids = likes.stream().map(MatchingService.ReceivedLike::fromUserId).toList();
        Map<UUID, CandidateRow> rows = candidates.findByIds(viewerId, ids, false);
        List<CandidateRow> visible = ids.stream().map(rows::get).filter(r -> r != null).toList();
        boolean locked = premium.likesListRequiresPremium()
                && !premium.has(viewerId, PremiumService.Entitlement.SEE_WHO_LIKES_YOU);
        return new LikesReceived(visible.size(), locked,
                locked ? List.of() : assemble(viewer, visible, Set.of(), likeInfo(likes)));
    }

    @Transactional(readOnly = true)
    public List<MatchItem> matches(UUID viewerId) {
        Viewer viewer = viewer(viewerId);
        List<MatchingService.MatchSummary> summaries = matching.activeMatches(viewerId);
        Set<UUID> others = summaries.stream().map(MatchingService.MatchSummary::otherUserId)
                .collect(Collectors.toSet());
        Map<UUID, CandidateRow> rows = candidates.findByIds(viewerId, others, false);
        Map<UUID, ProfileCard> cards = assemble(viewer, List.copyOf(rows.values()), others, Map.of()).stream()
                .collect(Collectors.toMap(ProfileCard::userId, Function.identity()));
        Map<UUID, ChatService.ConversationSummary> chats = chat.summaries(viewerId,
                summaries.stream().map(MatchingService.MatchSummary::matchId).toList());
        // Most recent activity first: the last message, or the match itself if nobody has written yet.
        return summaries.stream()
                .filter(s -> cards.containsKey(s.otherUserId()))
                .map(s -> {
                    ChatService.ConversationSummary c = chats.get(s.matchId());
                    return new MatchItem(s.matchId(), s.matchedAt(), cards.get(s.otherUserId()),
                            c == null ? null : c.lastMessage(), c == null ? 0 : c.unreadCount());
                })
                .sorted(Comparator.comparing((MatchItem m) ->
                        m.lastMessage() == null ? m.matchedAt() : m.lastMessage().createdAt()).reversed())
                .toList();
    }

    /** Someone's profile page. Not found if the viewer may not see them. */
    @Transactional(readOnly = true)
    public ProfileView profile(UUID viewerId, UUID targetId) {
        VisibilityPolicy.Access access = visibility.access(viewerId, targetId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        CandidateRow row = candidates.findByIds(viewerId, List.of(targetId), false).get(targetId);
        if (row == null) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        Set<UUID> matched = access.matched() ? Set.of(targetId) : Set.of();
        // Their like (with its comment) is shown on the page of someone who liked the viewer, until answered.
        Map<UUID, ExploreDtos.LikeInfo> like = access.likedViewer() && !access.matched()
                ? likeInfo(matching.pendingLikesReceived(viewerId).stream()
                        .filter(l -> l.fromUserId().equals(targetId)).toList())
                : Map.of();
        ProfileCard card = assemble(viewer(viewerId), List.of(row), matched, like).getFirst();
        return new ProfileView(card, access.likedViewer(),
                access.matched() ? matching.activeMatchId(viewerId, targetId).orElse(null) : null);
    }

    /** Answered daily picks leave the list. */
    @EventListener
    void onSwipe(MatchingEvents.SwipeRecorded event) {
        daily.markAnswered(event.swiperId(), event.targetId(),
                event.action().name().equals("LIKE") ? "LIKED" : "PASSED");
    }

    /** An undone pass puts the person back into today's picks, if they were one. */
    @EventListener
    void onSwipeUndone(MatchingEvents.SwipeUndone event) {
        daily.reopen(event.swiperId(), event.targetId(), LocalDate.now(clock));
    }

    // ------------------------------------------------------------------ helpers

    /**
     * Best compatibility first, with boosted people (Premium Boost, for 30 minutes) ahead of everyone else.
     * Boost only changes the order: every rule in {@link CandidateRepository#search} still applies.
     */
    private List<ProfileCard> rankedCandidates(Viewer viewer) {
        LocalDate today = LocalDate.now(clock);
        int viewerAge = Period.between(viewer.birthDate(), today).getYears();
        List<CandidateRow> rows = candidates.search(viewer, viewerAge, today, CANDIDATE_POOL);
        java.time.Instant now = clock.instant();
        Set<UUID> boosted = rows.stream()
                .filter(r -> r.boostUntil() != null && r.boostUntil().isAfter(now))
                .map(CandidateRow::userId).collect(Collectors.toSet());
        return assemble(viewer, rows, Set.of(), superLikesReceived(viewer.userId())).stream()
                .sorted(Comparator.comparing((ProfileCard c) -> !boosted.contains(c.userId()))
                        .thenComparing(Comparator.comparingInt((ProfileCard c) -> c.compatibility().score())
                                .reversed()))
                .toList();
    }

    /** Super Likes the viewer received, shown with a star on those people's cards. */
    private Map<UUID, ExploreDtos.LikeInfo> superLikesReceived(UUID viewerId) {
        return likeInfo(matching.pendingLikesReceived(viewerId).stream()
                .filter(MatchingService.ReceivedLike::superLike).toList());
    }

    private static Map<UUID, ExploreDtos.LikeInfo> likeInfo(List<MatchingService.ReceivedLike> likes) {
        return likes.stream().collect(Collectors.toMap(MatchingService.ReceivedLike::fromUserId,
                l -> new ExploreDtos.LikeInfo(l.superLike(), l.comment(), l.context()), (a, b) -> a));
    }

    /** "Active today" (last 24 hours) or "Active this week"; nothing for longer, so old accounts aren't labelled. */
    private String activity(java.time.Instant lastActiveAt) {
        if (lastActiveAt == null) {
            return null;
        }
        java.time.Duration since = java.time.Duration.between(lastActiveAt, clock.instant());
        if (since.compareTo(java.time.Duration.ofHours(24)) <= 0) {
            return "Active today";
        }
        return since.compareTo(java.time.Duration.ofDays(7)) <= 0 ? "Active this week" : null;
    }

    private Viewer viewer(UUID viewerId) {
        return candidates.findViewer(viewerId).orElse(null);
    }

    private Viewer requireCompleteViewer(UUID viewerId) {
        Viewer viewer = viewer(viewerId);
        if (viewer == null || !viewer.complete() || !viewer.hasLocation() || viewer.interestedIn().isEmpty()) {
            throw new ApiException(ErrorCode.PROFILE_INCOMPLETE);
        }
        return viewer;
    }

    /** Builds cards in the order of {@code rows}. {@code viewer} may be null (no profile yet: no scoring data). */
    private List<ProfileCard> assemble(Viewer viewer, List<CandidateRow> rows, Set<UUID> matchedOwners,
                                       Map<UUID, ExploreDtos.LikeInfo> likes) {
        if (rows.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = rows.stream().map(CandidateRow::userId).toList();
        Map<UUID, List<CandidateRepository.InterestTag>> interests =
                candidates.interestsOf(viewer == null ? ids : concat(ids, viewer.userId()));
        Set<Long> mine = viewer == null ? Set.of() : interests.getOrDefault(viewer.userId(), List.of()).stream()
                .map(CandidateRepository.InterestTag::id).collect(Collectors.toSet());
        Map<UUID, List<PhotoView>> photosByOwner = photos.shareablePhotos(ids, matchedOwners);
        Map<UUID, List<ProfileDtos.PromptAnswerResponse>> prompts = profiles.promptsOf(ids);
        LocalDate today = LocalDate.now(clock);

        return rows.stream().map(row -> {
            List<InterestTag> tags = interests.getOrDefault(row.userId(), List.of()).stream()
                    .map(t -> new InterestTag(t.id(), t.name(), mine.contains(t.id()))).toList();
            List<String> shared = tags.stream().filter(InterestTag::shared).map(InterestTag::name).toList();
            CompatibilityScorer.Result score = CompatibilityScorer.score(
                    new CompatibilityScorer.Person(viewer == null ? null : viewer.relationshipGoal(),
                            viewer == null ? null : viewer.birthDate()),
                    new CompatibilityScorer.Person(row.relationshipGoal(), row.birthDate()),
                    shared, row.distanceMeters(), row.showDistance(), row.showAge(), today);
            return new ProfileCard(row.userId(), row.displayName(),
                    row.showAge() ? Period.between(row.birthDate(), today).getYears() : null,
                    row.city(),
                    row.showDistance() ? DistanceBuckets.describe(row.distanceMeters()) : null,
                    row.bio(), row.education(), row.profession(), row.relationshipGoal(), row.verified(),
                    photosByOwner.getOrDefault(row.userId(), List.of()), tags,
                    new Compatibility(score.score(), score.reasons()),
                    prompts.getOrDefault(row.userId(), List.of()), activity(row.lastActiveAt()),
                    likes.get(row.userId()));
        }).toList();
    }

    private static List<UUID> concat(Collection<UUID> ids, UUID extra) {
        return java.util.stream.Stream.concat(ids.stream(), java.util.stream.Stream.of(extra)).distinct().toList();
    }
}
