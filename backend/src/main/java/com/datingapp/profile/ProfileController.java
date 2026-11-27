package com.datingapp.profile;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.profile.ProfileDtos.InterestResponse;
import com.datingapp.profile.ProfileDtos.MyProfileResponse;
import com.datingapp.profile.ProfileDtos.UpdateBasicsRequest;
import com.datingapp.profile.ProfileDtos.UpdateInterestsRequest;
import com.datingapp.profile.ProfileDtos.UpdateLocationRequest;
import com.datingapp.profile.ProfileDtos.UpdatePreferencesRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Profile")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping("/me/profile")
    @Operation(summary = "Get my full profile and onboarding completion")
    public ApiResponse<MyProfileResponse> getMyProfile(@CurrentUserId UUID userId) {
        return ApiResponse.ok(profileService.getMyProfile(userId));
    }

    @PutMapping("/me/profile")
    @Operation(summary = "Create or update my profile basics (18+ only)")
    public ApiResponse<MyProfileResponse> updateBasics(@CurrentUserId UUID userId,
                                                       @Valid @RequestBody UpdateBasicsRequest body) {
        return ApiResponse.ok(profileService.updateBasics(userId, body));
    }

    @PutMapping("/me/preferences")
    @Operation(summary = "Set who I want to see")
    public ApiResponse<MyProfileResponse> updatePreferences(@CurrentUserId UUID userId,
                                                            @Valid @RequestBody UpdatePreferencesRequest body) {
        return ApiResponse.ok(profileService.updatePreferences(userId, body));
    }

    @PutMapping("/me/interests")
    @Operation(summary = "Replace my interests (3 to 10)")
    public ApiResponse<MyProfileResponse> updateInterests(@CurrentUserId UUID userId,
                                                          @Valid @RequestBody UpdateInterestsRequest body) {
        return ApiResponse.ok(profileService.updateInterests(userId, body.interestIds()));
    }

    @PutMapping("/me/location")
    @Operation(summary = "Set my location. It is stored rounded to about 1 km.")
    public ApiResponse<MyProfileResponse> updateLocation(@CurrentUserId UUID userId,
                                                         @Valid @RequestBody UpdateLocationRequest body) {
        return ApiResponse.ok(profileService.updateLocation(userId, body));
    }

    @GetMapping("/me/privacy")
    @Operation(summary = "My privacy settings")
    public ApiResponse<ProfileService.PrivacySettings> privacy(@CurrentUserId UUID userId) {
        return ApiResponse.ok(profileService.privacy(userId));
    }

    @PutMapping("/me/privacy")
    @Operation(summary = "Change who can find me and what they see")
    public ApiResponse<ProfileService.PrivacySettings> updatePrivacy(
            @CurrentUserId UUID userId, @Valid @RequestBody PrivacyRequest body) {
        return ApiResponse.ok(profileService.updatePrivacy(userId,
                new ProfileService.PrivacySettings(body.visibility(), body.showAge(), body.showDistance(),
                        body.showActivity() == null || body.showActivity())));
    }

    public record PrivacyRequest(@jakarta.validation.constraints.NotNull ProfileService.Visibility visibility,
                                 boolean showAge, boolean showDistance,
                                 // Optional: older app versions don't send it, which keeps it on.
                                 Boolean showActivity) {
    }

    @GetMapping("/prompts")
    @Operation(summary = "List the prompts users can answer on their profile")
    public ApiResponse<List<ProfileDtos.PromptResponse>> listPrompts() {
        return ApiResponse.ok(profileService.listPrompts());
    }

    @PutMapping("/me/prompts")
    @Operation(summary = "Replace my prompt answers (up to 3, in display order)")
    public ApiResponse<MyProfileResponse> updatePrompts(@CurrentUserId UUID userId,
                                                        @Valid @RequestBody ProfileDtos.UpdatePromptsRequest body) {
        return ApiResponse.ok(profileService.updatePrompts(userId, body.answers()));
    }

    @GetMapping("/interests")
    @Operation(summary = "List the interests users can choose from")
    public ApiResponse<List<InterestResponse>> listInterests() {
        return ApiResponse.ok(profileService.listInterests());
    }
}
