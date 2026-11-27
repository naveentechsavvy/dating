package com.datingapp.explore;

import com.datingapp.chat.ChatService;
import com.datingapp.media.PhotoService.PhotoView;
import com.datingapp.profile.ProfileDtos;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Response bodies for {@link ExploreController}. */
public final class ExploreDtos {

    private ExploreDtos() {
    }

    public record InterestTag(long id, String name, boolean shared) {
    }

    public record Compatibility(int score, List<String> reasons) {
    }

    /**
     * How a person liked the viewer. Only sent where the viewer may know about the like: Super Likes (which are
     * shown on purpose), the unlocked Likes list, and profile pages of people who liked the viewer.
     * {@code context}: what the like was about ("Liked your photo"), or null.
     */
    public record LikeInfo(boolean superLike, String comment, String context) {
    }

    /**
     * Another person as the viewer may see them. {@code age} and {@code distance} are null when that person
     * hides them. {@code distance} is a rough bucket such as "Less than 5 km away", never an exact figure.
     * {@code activity} is "Active today" or "Active this week", or null (inactive longer, or hidden by them).
     * {@code like} is set only when the viewer may see how this person liked them.
     */
    public record ProfileCard(UUID userId, String displayName, Integer age, String city, String distance,
                              String bio, String education, String profession, String relationshipGoal,
                              boolean verified, List<PhotoView> photos, List<InterestTag> interests,
                              Compatibility compatibility, List<ProfileDtos.PromptAnswerResponse> prompts,
                              String activity, LikeInfo like) {

        ProfileCard withLike(LikeInfo info) {
            return new ProfileCard(userId, displayName, age, city, distance, bio, education, profession,
                    relationshipGoal, verified, photos, interests, compatibility, prompts, activity, info);
        }
    }

    /** {@code locked}: only {@code count} is given; {@code profiles} is empty until the viewer has Premium. */
    public record LikesReceived(int count, boolean locked, List<ProfileCard> profiles) {
    }

    public record DailyPicks(LocalDate date, List<ProfileCard> picks) {
    }

    /** A conversation in the match list. {@code lastMessage} is null until someone writes. */
    public record MatchItem(UUID matchId, Instant matchedAt, ProfileCard profile,
                            ChatService.MessageView lastMessage, int unreadCount) {
    }

    /** A profile page: the card plus how the viewer relates to this person. */
    public record ProfileView(ProfileCard profile, boolean likedYou, UUID matchId) {
    }
}
