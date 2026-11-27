package com.datingapp.dates;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.dates.DateIdeasService.DateIdea;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Date ideas")
public class DateIdeasController {

    private final DateIdeasService dateIdeas;

    public DateIdeasController(DateIdeasService dateIdeas) {
        this.dateIdeas = dateIdeas;
    }

    @GetMapping("/matches/{matchId}/date-ideas")
    @Operation(summary = "Public places for a first date near me")
    public ApiResponse<List<DateIdea>> forMatch(@CurrentUserId UUID userId, @PathVariable UUID matchId) {
        return ApiResponse.ok(dateIdeas.forMatch(userId, matchId));
    }
}
