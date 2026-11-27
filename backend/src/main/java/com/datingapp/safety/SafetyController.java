package com.datingapp.safety;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.safety.SafetyService.BlockedUserView;
import com.datingapp.safety.SafetyService.ReportCreated;
import com.datingapp.safety.SafetyService.ReportReason;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Safety")
public class SafetyController {

    private final SafetyService safety;

    public SafetyController(SafetyService safety) {
        this.safety = safety;
    }

    public record BlockRequest(@NotNull UUID userId) {
    }

    public record ReportRequest(@NotNull UUID userId, UUID messageId, @NotNull ReportReason reason,
                                @Size(max = 1000) String details, Boolean alsoBlock) {
    }

    @PostMapping("/blocks")
    @Operation(summary = "Block someone. Ends any match; they are not told.")
    public ApiResponse<Void> block(@CurrentUserId UUID userId, @Valid @RequestBody BlockRequest body) {
        safety.block(userId, body.userId());
        return ApiResponse.ok(null);
    }

    @DeleteMapping("/blocks/{blockedUserId}")
    @Operation(summary = "Unblock someone")
    public ApiResponse<Void> unblock(@CurrentUserId UUID userId, @PathVariable UUID blockedUserId) {
        safety.unblock(userId, blockedUserId);
        return ApiResponse.ok(null);
    }

    @GetMapping("/blocks")
    @Operation(summary = "People I blocked")
    public ApiResponse<List<BlockedUserView>> blocked(@CurrentUserId UUID userId) {
        return ApiResponse.ok(safety.blockedUsers(userId));
    }

    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Report a person or one of their messages to the moderators")
    public ApiResponse<ReportCreated> report(@CurrentUserId UUID userId, @Valid @RequestBody ReportRequest body) {
        return ApiResponse.ok(safety.report(userId, body.userId(), body.messageId(), body.reason(), body.details(),
                Boolean.TRUE.equals(body.alsoBlock())));
    }
}
