package com.datingapp.user;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Account")
public class AccountController {

    private final UserService userService;

    public AccountController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    @Operation(summary = "Get the signed-in user's account")
    public ApiResponse<AccountResponse> me(@CurrentUserId UUID userId) {
        return ApiResponse.ok(AccountResponse.from(userService.getAccount(userId)));
    }

    public record AccountResponse(UUID id, String email, String phone, UserStatus status,
                                  boolean emailVerified, boolean phoneVerified, Instant createdAt) {

        static AccountResponse from(UserAccount a) {
            return new AccountResponse(a.id(), a.email(), a.phone(), a.status(),
                    a.emailVerifiedAt() != null, a.phoneVerifiedAt() != null, a.createdAt());
        }
    }
}
