package com.datingapp.profile;

import com.datingapp.media.PhotoService.PhotoView;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Request and response bodies for {@link ProfileController}. */
public final class ProfileDtos {

    private ProfileDtos() {
    }

    public record UpdateBasicsRequest(
            @NotBlank @Size(max = 50)
            // Surrounding whitespace is allowed here because the service trims it before saving.
            @Pattern(regexp = "^\\s*[\\p{L}\\p{M}][\\p{L}\\p{M} '.-]*\\s*$",
                    message = "Use letters, spaces, apostrophes, dots or hyphens.")
            String displayName,
            @NotNull LocalDate birthDate,
            @NotNull Gender gender,
            @Size(max = 500) String bio,
            @Size(max = 120) String education,
            @Size(max = 120) String profession,
            RelationshipGoal relationshipGoal) {
    }

    public record UpdatePreferencesRequest(
            @NotNull @Min(18) @Max(120) Integer minAge,
            @NotNull @Min(18) @Max(120) Integer maxAge,
            @NotNull @Min(1) @Max(500) Integer maxDistanceKm,
            @NotEmpty Set<@NotNull Gender> interestedIn,
            @NotNull Set<@NotNull RelationshipGoal> relationshipGoals) {
    }

    public record UpdateInterestsRequest(
            @NotNull
            @Size(min = ProfileService.MIN_INTERESTS, max = ProfileService.MAX_INTERESTS,
                    message = "Choose between 3 and 10 interests.")
            Set<@NotNull Long> interestIds) {
    }

    public record PromptAnswerRequest(@NotNull Long promptId, @NotBlank @Size(max = 300) String answer) {
    }

    /** Replaces my prompt answers, in display order. An empty list removes them all. */
    public record UpdatePromptsRequest(
            @NotNull @Size(max = ProfileService.MAX_PROMPTS, message = "Choose up to 3 prompts.")
            List<@NotNull @jakarta.validation.Valid PromptAnswerRequest> answers) {
    }

    public record PromptResponse(long id, String text, String category) {
    }

    public record PromptAnswerResponse(long promptId, String prompt, String answer) {
    }

    public record UpdateLocationRequest(
            @NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double latitude,
            @NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double longitude,
            @NotBlank @Size(max = 100) String city) {
    }

    public record InterestResponse(long id, String name, String category) {

        static InterestResponse from(Interest i) {
            return new InterestResponse(i.getId(), i.getName(), i.getCategory());
        }
    }

    public record BasicsResponse(String displayName, LocalDate birthDate, int age, Gender gender, String bio,
                                 String education, String profession, RelationshipGoal relationshipGoal) {
    }

    public record PreferencesResponse(int minAge, int maxAge, int maxDistanceKm, List<Gender> interestedIn,
                                      List<RelationshipGoal> relationshipGoals) {

        static PreferencesResponse from(UserPreferences p) {
            return new PreferencesResponse(p.getMinAge(), p.getMaxAge(), p.getMaxDistanceKm(),
                    p.getInterestedIn(), p.getRelationshipGoals());
        }
    }

    /** The user's own (already rounded, about 1 km) location. Other users never see coordinates. */
    public record LocationResponse(double latitude, double longitude, String city, Instant updatedAt) {
    }

    /** Which onboarding steps are done. {@code complete} means the profile can appear in discovery. */
    public record CompletionResponse(boolean basics, boolean photos, boolean interests, boolean preferences,
                                     boolean location, boolean complete, Instant completedAt) {
    }

    /** Everything the app needs to render and edit "My profile" in one response. */
    public record MyProfileResponse(UUID userId, BasicsResponse basics, List<PhotoView> photos,
                                    List<InterestResponse> interests, PreferencesResponse preferences,
                                    LocationResponse location, CompletionResponse completion,
                                    List<PromptAnswerResponse> prompts) {
    }
}
