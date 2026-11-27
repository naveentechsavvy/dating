package com.datingapp.profile;

import com.datingapp.common.api.ApiError;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.exception.ValidationException;
import com.datingapp.media.PhotoService;
import com.datingapp.media.PhotosChangedEvent;
import com.datingapp.profile.ProfileDtos.BasicsResponse;
import com.datingapp.profile.ProfileDtos.CompletionResponse;
import com.datingapp.profile.ProfileDtos.InterestResponse;
import com.datingapp.profile.ProfileDtos.LocationResponse;
import com.datingapp.profile.ProfileDtos.MyProfileResponse;
import com.datingapp.profile.ProfileDtos.PreferencesResponse;
import com.datingapp.profile.ProfileDtos.UpdateBasicsRequest;
import com.datingapp.profile.ProfileDtos.UpdateLocationRequest;
import com.datingapp.profile.ProfileDtos.UpdatePreferencesRequest;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Profile basics, discovery preferences, interests and location, plus profile completion.
 * A profile is complete (and can appear in discovery from Phase 4) when it has basics, at least one photo,
 * 3-10 interests, preferences and a location.
 */
@Service
public class ProfileService {

    static final int MIN_INTERESTS = 3;
    static final int MAX_INTERESTS = 10;
    static final int MIN_AGE = 18;
    static final int MAX_PROMPTS = 3;
    private static final LocalDate EARLIEST_BIRTH_DATE = LocalDate.of(1900, 1, 1);
    // 2 decimal places is about 1.1 km at the equator: precise enough for distance, not for finding a home.
    private static final int COORDINATE_DECIMALS = 2;

    private final UserProfileRepository profiles;
    private final UserPreferencesRepository preferences;
    private final InterestRepository interests;
    private final UserInterestRepository userInterests;
    private final PhotoService photoService;
    private final PromptRepository prompts;
    private final Clock clock;

    ProfileService(UserProfileRepository profiles, UserPreferencesRepository preferences,
                   InterestRepository interests, UserInterestRepository userInterests, PhotoService photoService,
                   PromptRepository prompts, Clock clock) {
        this.profiles = profiles;
        this.preferences = preferences;
        this.interests = interests;
        this.userInterests = userInterests;
        this.photoService = photoService;
        this.prompts = prompts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MyProfileResponse getMyProfile(UUID userId) {
        Optional<UserProfile> profile = profiles.findById(userId);
        BasicsResponse basics = profile.map(this::toBasics).orElse(null);
        LocationResponse location = profile.flatMap(p -> profiles.findLocation(userId)
                .map(l -> new LocationResponse(l.getLatitude(), l.getLongitude(), p.getCity(),
                        p.getLocationUpdatedAt()))).orElse(null);
        PreferencesResponse prefs = preferences.findById(userId).map(PreferencesResponse::from).orElse(null);
        List<InterestResponse> selected = interests.findSelectedBy(userId).stream()
                .map(InterestResponse::from).toList();
        List<PhotoService.PhotoView> photos = photoService.listPhotos(userId);

        boolean complete = basics != null && !photos.isEmpty() && selected.size() >= MIN_INTERESTS
                && prefs != null && location != null;
        CompletionResponse completion = new CompletionResponse(basics != null, !photos.isEmpty(),
                selected.size() >= MIN_INTERESTS, prefs != null, location != null, complete,
                profile.map(UserProfile::getProfileCompletedAt).orElse(null));
        return new MyProfileResponse(userId, basics, photos, selected, prefs, location, completion,
                promptsOf(List.of(userId)).getOrDefault(userId, List.of()));
    }

    @Transactional
    public MyProfileResponse updateBasics(UUID userId, UpdateBasicsRequest request) {
        validateBirthDate(request.birthDate());
        UserProfile profile = profiles.findById(userId).orElseGet(() -> new UserProfile(userId));
        profile.updateBasics(request.displayName().trim(), request.birthDate(), request.gender(),
                clean(request.bio()), clean(request.education()), clean(request.profession()),
                request.relationshipGoal());
        profiles.save(profile);
        return recomputeAndGet(userId);
    }

    @Transactional
    public MyProfileResponse updatePreferences(UUID userId, UpdatePreferencesRequest request) {
        if (request.minAge() > request.maxAge()) {
            throw new ValidationException(new ApiError.FieldViolation("maxAge",
                    "Maximum age must be at least the minimum age."));
        }
        UserPreferences prefs = preferences.findById(userId).orElseGet(() -> new UserPreferences(userId));
        prefs.update(request.minAge(), request.maxAge(), request.maxDistanceKm(), request.interestedIn(),
                request.relationshipGoals());
        preferences.save(prefs);
        return recomputeAndGet(userId);
    }

    @Transactional
    public MyProfileResponse updateInterests(UUID userId, Set<Long> interestIds) {
        List<Interest> found = interests.findByIdInAndActiveTrue(interestIds);
        if (found.size() != interestIds.size()) {
            throw new ApiException(ErrorCode.INVALID_INTEREST);
        }
        userInterests.deleteAllForUser(userId);
        Instant now = clock.instant();
        userInterests.saveAll(found.stream().map(i -> new UserInterest(userId, i.getId(), now)).toList());
        userInterests.flush();
        return recomputeAndGet(userId);
    }

    /** Stores the location rounded to about 1 km. Requires profile basics to exist first. */
    @Transactional
    public MyProfileResponse updateLocation(UUID userId, UpdateLocationRequest request) {
        UserProfile profile = profiles.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.PROFILE_NOT_FOUND));
        profile.updateCity(request.city().trim(), clock.instant());
        profiles.updateLocation(userId, round(request.latitude()), round(request.longitude()));
        return recomputeAndGet(userId);
    }

    public enum Visibility { PUBLIC, MATCHES_ONLY, HIDDEN }

    /**
     * {@code PUBLIC}: shown in discovery. {@code MATCHES_ONLY} and {@code HIDDEN}: not shown in discovery;
     * matches, and people you have liked, can still see the profile.
     */
    public record PrivacySettings(Visibility visibility, boolean showAge, boolean showDistance, boolean showActivity) {
    }

    @Transactional(readOnly = true)
    public PrivacySettings privacy(UUID userId) {
        UserProfile p = profiles.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.PROFILE_NOT_FOUND));
        return new PrivacySettings(Visibility.valueOf(p.getVisibility()), p.isShowAge(), p.isShowDistance(),
                p.isShowActivity());
    }

    @Transactional
    public PrivacySettings updatePrivacy(UUID userId, PrivacySettings settings) {
        UserProfile p = profiles.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.PROFILE_NOT_FOUND));
        p.updatePrivacy(settings.visibility().name(), settings.showAge(), settings.showDistance(),
                settings.showActivity());
        profiles.save(p);
        return settings;
    }

    public record InterestAdmin(long id, String name, String category, boolean active) {
    }

    @Transactional(readOnly = true)
    public List<InterestAdmin> allInterests() {
        return interests.findAll(org.springframework.data.domain.Sort.by("category", "name")).stream()
                .map(i -> new InterestAdmin(i.getId(), i.getName(), i.getCategory(), i.isActive())).toList();
    }

    /**
     * Creates ({@code id} null) or updates an interest. Deactivating hides it from the picker; people who already
     * chose it keep it until they edit their interests.
     */
    @Transactional
    public InterestAdmin saveInterest(Long id, String name, String category, boolean active) {
        String cleanName = name == null ? "" : name.strip();
        String cleanCategory = category == null ? "" : category.strip();
        if (cleanName.isEmpty() || cleanName.length() > 50 || cleanCategory.isEmpty() || cleanCategory.length() > 50) {
            throw new ValidationException(new ApiError.FieldViolation("name", "Name and category are required (50 characters max)."));
        }
        Long savedId = id;
        if (id == null) {
            savedId = interests.insertInterest(cleanName, cleanCategory, active);
        } else if (interests.updateInterest(id, cleanName, cleanCategory, active) == 0) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return new InterestAdmin(savedId, cleanName, cleanCategory, active);
    }

    // ------------------------------------------------------------------ prompts

    @Transactional(readOnly = true)
    public List<ProfileDtos.PromptResponse> listPrompts() {
        return prompts.prompts(true).stream()
                .map(p -> new ProfileDtos.PromptResponse(p.id(), p.text(), p.category())).toList();
    }

    /** Replaces the user's prompt answers (0 to 3, each prompt once, in display order). */
    @Transactional
    public MyProfileResponse updatePrompts(UUID userId, List<ProfileDtos.PromptAnswerRequest> answers) {
        profiles.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.PROFILE_NOT_FOUND));
        Set<Long> ids = new java.util.LinkedHashSet<>();
        answers.forEach(a -> ids.add(a.promptId()));
        if (answers.size() > MAX_PROMPTS || ids.size() != answers.size() || prompts.countActive(ids) != ids.size()) {
            throw new ApiException(ErrorCode.INVALID_PROMPT);
        }
        List<java.util.Map.Entry<Long, String>> clean = answers.stream()
                .map(a -> java.util.Map.entry(a.promptId(), a.answer().strip()))
                .toList();
        if (clean.stream().anyMatch(e -> e.getValue().isEmpty())) {
            throw new ValidationException(new ApiError.FieldViolation("answers", "Write an answer for each prompt."));
        }
        prompts.replaceAnswers(userId, clean);
        return getMyProfile(userId);
    }

    /** Prompt answers for several people (for profile cards). */
    @Transactional(readOnly = true)
    public java.util.Map<UUID, List<ProfileDtos.PromptAnswerResponse>> promptsOf(java.util.Collection<UUID> userIds) {
        java.util.Map<UUID, List<ProfileDtos.PromptAnswerResponse>> result = new java.util.HashMap<>();
        prompts.answersOf(userIds).forEach((user, list) -> result.put(user, list.stream()
                .map(a -> new ProfileDtos.PromptAnswerResponse(a.promptId(), a.prompt(), a.answer())).toList()));
        return result;
    }

    /** Whether the user's profile shows an answer to this prompt. */
    @Transactional(readOnly = true)
    public boolean showsPrompt(UUID userId, long promptId) {
        return prompts.hasAnswer(userId, promptId);
    }

    public record PromptAdmin(long id, String text, String category, boolean active) {
    }

    @Transactional(readOnly = true)
    public List<PromptAdmin> allPrompts() {
        return prompts.prompts(false).stream()
                .map(p -> new PromptAdmin(p.id(), p.text(), p.category(), p.active())).toList();
    }

    /** Creates ({@code id} null) or updates a prompt. Inactive prompts can't be chosen; existing answers stay. */
    @Transactional
    public PromptAdmin savePrompt(Long id, String text, String category, boolean active) {
        String cleanText = text == null ? "" : text.strip();
        if (cleanText.isEmpty() || cleanText.length() > 150) {
            throw new ValidationException(new ApiError.FieldViolation("text", "Write a prompt of up to 150 characters."));
        }
        if (prompts.textTaken(cleanText, id)) {
            throw new ValidationException(new ApiError.FieldViolation("text", "This prompt already exists."));
        }
        String cleanCategory = clean(category);
        long savedId;
        if (id == null) {
            savedId = prompts.insert(cleanText, cleanCategory, active);
        } else if (prompts.update(id, cleanText, cleanCategory, active)) {
            savedId = id;
        } else {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return new PromptAdmin(savedId, cleanText, cleanCategory, active);
    }

    @Transactional(readOnly = true)
    public List<InterestResponse> listInterests() {
        return interests.findByActiveTrueOrderByCategoryAscNameAsc().stream().map(InterestResponse::from).toList();
    }

    /** Photos live in the media module; keep the completion timestamp in step when they change. */
    @EventListener
    void onPhotosChanged(PhotosChangedEvent event) {
        recompute(event.userId());
    }

    private MyProfileResponse recomputeAndGet(UUID userId) {
        recompute(userId);
        return getMyProfile(userId);
    }

    private void recompute(UUID userId) {
        profiles.findById(userId).ifPresent(profile -> {
            boolean complete = profile.getCity() != null
                    && photoService.countPhotos(userId) > 0
                    && interests.countSelectedBy(userId) >= MIN_INTERESTS
                    && preferences.existsById(userId);
            profile.setCompleted(complete, clock.instant());
            profiles.saveAndFlush(profile);
        });
    }

    private void validateBirthDate(LocalDate birthDate) {
        LocalDate today = LocalDate.now(clock);
        if (birthDate.isAfter(today) || birthDate.isBefore(EARLIEST_BIRTH_DATE)) {
            throw new ValidationException(new ApiError.FieldViolation("birthDate", "Enter a valid date of birth."));
        }
        if (Period.between(birthDate, today).getYears() < MIN_AGE) {
            throw new ApiException(ErrorCode.AGE_REQUIREMENT_NOT_MET);
        }
    }

    private BasicsResponse toBasics(UserProfile p) {
        if (p.getDisplayName() == null) {
            return null;
        }
        int age = Period.between(p.getBirthDate(), LocalDate.now(clock)).getYears();
        return new BasicsResponse(p.getDisplayName(), p.getBirthDate(), age, p.getGender(), p.getBio(),
                p.getEducation(), p.getProfession(), p.getRelationshipGoal());
    }

    private static double round(double coordinate) {
        return BigDecimal.valueOf(coordinate).setScale(COORDINATE_DECIMALS, RoundingMode.HALF_UP).doubleValue();
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
