package com.datingapp.explore;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.explore.ExploreDtos.DailyPicks;
import com.datingapp.explore.ExploreDtos.MatchItem;
import com.datingapp.explore.ExploreDtos.ProfileCard;
import com.datingapp.explore.ExploreDtos.ProfileView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Explore")
public class ExploreController {

    private final ExploreService exploreService;

    public ExploreController(ExploreService exploreService) {
        this.exploreService = exploreService;
    }

    @GetMapping("/discover")
    @Operation(summary = "People to like or pass on, best compatibility first (requires a complete profile)")
    public ApiResponse<List<ProfileCard>> discover(@CurrentUserId UUID userId,
                                                   @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(exploreService.discover(userId, limit));
    }

    @GetMapping("/recommendations/daily")
    @Operation(summary = "Today's top picks (the same all day; answered picks drop out)")
    public ApiResponse<DailyPicks> daily(@CurrentUserId UUID userId) {
        return ApiResponse.ok(exploreService.dailyPicks(userId));
    }

    @GetMapping("/likes/received")
    @Operation(summary = "People who liked me and are waiting for my answer (profiles only with Premium)")
    public ApiResponse<ExploreDtos.LikesReceived> likesReceived(@CurrentUserId UUID userId) {
        return ApiResponse.ok(exploreService.likesReceived(userId));
    }

    @GetMapping("/matches")
    @Operation(summary = "My active matches, newest first")
    public ApiResponse<List<MatchItem>> matches(@CurrentUserId UUID userId) {
        return ApiResponse.ok(exploreService.matches(userId));
    }

    @GetMapping("/users/{targetUserId}")
    @Operation(summary = "Someone's profile, if I'm allowed to see it")
    public ApiResponse<ProfileView> profile(@CurrentUserId UUID userId, @PathVariable UUID targetUserId) {
        return ApiResponse.ok(exploreService.profile(userId, targetUserId));
    }
}
