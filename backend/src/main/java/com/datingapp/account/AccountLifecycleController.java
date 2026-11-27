package com.datingapp.account;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Account")
public class AccountLifecycleController {

    private final AccountService accounts;

    public AccountLifecycleController(AccountService accounts) {
        this.accounts = accounts;
    }

    public record DeleteAccountRequest(@NotNull @Size(max = 128) String password) {
    }

    @PostMapping("/deactivate")
    @Operation(summary = "Hide my profile and sign out everywhere. Signing in again reactivates it.")
    public ApiResponse<Void> deactivate(@CurrentUserId UUID userId) {
        accounts.deactivate(userId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/delete")
    @Operation(summary = "Permanently delete my account (requires my password)")
    public ApiResponse<Void> delete(@CurrentUserId UUID userId, @Valid @RequestBody DeleteAccountRequest body) {
        accounts.delete(userId, body.password());
        return ApiResponse.ok(null);
    }

    @GetMapping("/export")
    @Operation(summary = "Download a copy of my data")
    public ApiResponse<JsonNode> export(@CurrentUserId UUID userId) {
        return ApiResponse.ok(accounts.export(userId));
    }
}
