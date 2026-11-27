package com.datingapp.system;

import com.datingapp.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Lightweight public endpoint used by the mobile app and admin panel to confirm the API is reachable.
 * Infrastructure health (database, cache) is reported separately by /actuator/health.
 */
@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "System")
public class SystemController {

    @GetMapping("/status")
    @Operation(summary = "Check that the API is reachable")
    public ApiResponse<SystemStatusResponse> status() {
        return ApiResponse.ok(new SystemStatusResponse("UP", "v1", Instant.now()));
    }

    public record SystemStatusResponse(String status, String apiVersion, Instant serverTime) {
    }
}
