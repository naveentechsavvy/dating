package com.datingapp.matching;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Matching")
public class MatchingController {

    private final MatchingService matchingService;

    public MatchingController(MatchingService matchingService) {
        this.matchingService = matchingService;
    }

    /**
     * {@code superLike}, {@code comment}, {@code photoId} and {@code promptId} are optional and only allowed
     * with a like. {@code photoId} or {@code promptId} says which part of the profile the like is about.
     */
    public record SwipeRequest(@NotNull UUID targetUserId, @NotNull SwipeAction action, Boolean superLike,
                               @Size(max = MatchingService.MAX_COMMENT) String comment, UUID photoId,
                               Long promptId) {
    }

    public record UndoResult(UUID targetUserId) {
    }

    @PostMapping("/swipes")
    @Operation(summary = "Like or pass on someone. Returns the match if they already liked you.")
    public ApiResponse<MatchingService.SwipeResult> swipe(@CurrentUserId UUID userId,
                                                          @Valid @RequestBody SwipeRequest body) {
        boolean hasExtras = Boolean.TRUE.equals(body.superLike()) || body.comment() != null
                || body.photoId() != null || body.promptId() != null;
        MatchingService.LikeOptions options = hasExtras
                ? new MatchingService.LikeOptions(Boolean.TRUE.equals(body.superLike()), body.comment(),
                        body.photoId(), body.promptId())
                : MatchingService.LikeOptions.NONE;
        return ApiResponse.ok(matchingService.swipe(userId, body.targetUserId(), body.action(), options));
    }

    @PostMapping("/swipes/undo")
    @Operation(summary = "Take back my last pass (Premium). Returns the person who can be shown again.")
    public ApiResponse<UndoResult> undo(@CurrentUserId UUID userId) {
        return ApiResponse.ok(new UndoResult(matchingService.undoLastPass(userId)));
    }

    @DeleteMapping("/matches/{matchId}")
    @Operation(summary = "Unmatch")
    public ApiResponse<Void> unmatch(@CurrentUserId UUID userId, @PathVariable UUID matchId) {
        matchingService.unmatch(userId, matchId);
        return ApiResponse.ok(null);
    }
}
