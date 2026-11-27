package com.datingapp.explore;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.matching.MatchingService;
import com.datingapp.premium.PremiumService;
import com.datingapp.profile.BoostService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** What the Discover screen needs to show its extra buttons honestly: Super Likes left, Undo and Boost. */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Explore")
public class PerksController {

    private final MatchingService matching;
    private final PremiumService premium;
    private final BoostService boost;

    public PerksController(MatchingService matching, PremiumService premium, BoostService boost) {
        this.matching = matching;
        this.premium = premium;
        this.boost = boost;
    }

    public record Perks(int superLikesLeft, int superLikesPerDay, boolean canUndo,
                        BoostService.BoostStatus boost) {
    }

    @GetMapping("/perks")
    @Operation(summary = "Super Likes left today, and whether Undo and Boost are available to me")
    public ApiResponse<Perks> perks(@CurrentUserId UUID userId) {
        MatchingService.SuperLikes superLikes = matching.superLikes(userId);
        return ApiResponse.ok(new Perks(superLikes.left(), superLikes.perDay(),
                premium.has(userId, PremiumService.Entitlement.UNDO), boost.status(userId)));
    }

    @PostMapping("/boost")
    @Operation(summary = "Boost my profile for 30 minutes (Premium, once a day)")
    public ApiResponse<BoostService.BoostStatus> boost(@CurrentUserId UUID userId) {
        return ApiResponse.ok(boost.boost(userId));
    }
}
