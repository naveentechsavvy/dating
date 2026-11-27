package com.datingapp.auth;

import com.datingapp.auth.AuthDtos.AuthResponse;
import com.datingapp.auth.AuthDtos.ForgotPasswordRequest;
import com.datingapp.auth.AuthDtos.LoginRequest;
import com.datingapp.auth.AuthDtos.OtpChallengeResponse;
import com.datingapp.auth.AuthDtos.RefreshRequest;
import com.datingapp.auth.AuthDtos.RegisterRequest;
import com.datingapp.auth.AuthDtos.ResendOtpRequest;
import com.datingapp.auth.AuthDtos.ResetPasswordRequest;
import com.datingapp.auth.AuthDtos.VerifyOtpRequest;
import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Public authentication endpoints. All of them are listed as public in {@code SecurityConfig}. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account and send a verification code")
    public ApiResponse<OtpChallengeResponse> register(@Valid @RequestBody RegisterRequest body,
                                                      HttpServletRequest request) {
        return ApiResponse.ok(OtpChallengeResponse.from(
                authService.register(body.identifier(), body.password(), ClientInfo.from(request))));
    }

    @PostMapping("/register/verify")
    @Operation(summary = "Verify the sign-up code and sign in")
    public ApiResponse<AuthResponse> verifyRegistration(@Valid @RequestBody VerifyOtpRequest body,
                                                        HttpServletRequest request) {
        return ApiResponse.ok(authService.verifyRegistration(body.challengeId(), body.code(),
                ClientInfo.from(request)));
    }

    @PostMapping("/otp/resend")
    @Operation(summary = "Send a new code for a sign-up or password-reset challenge")
    public ApiResponse<OtpChallengeResponse> resend(@Valid @RequestBody ResendOtpRequest body) {
        return ApiResponse.ok(OtpChallengeResponse.from(authService.resendOtp(body.challengeId())));
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in with an email or phone number and a password")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return ApiResponse.ok(authService.login(body.identifier(), body.password(), ClientInfo.from(request)));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Exchange a refresh token for new tokens (the old refresh token stops working)")
    public ApiResponse<AuthResponse> refresh(@Valid @RequestBody RefreshRequest body, HttpServletRequest request) {
        return ApiResponse.ok(authService.refresh(body.refreshToken(), ClientInfo.from(request)));
    }

    @PostMapping("/logout")
    @Operation(summary = "End the session that owns this refresh token")
    public ApiResponse<Void> logout(@Valid @RequestBody RefreshRequest body) {
        authService.logout(body.refreshToken());
        return ApiResponse.ok(null);
    }

    @PostMapping("/password/forgot")
    @Operation(summary = "Send a password-reset code (same response whether or not the account exists)")
    public ApiResponse<OtpChallengeResponse> forgotPassword(@Valid @RequestBody ForgotPasswordRequest body,
                                                            HttpServletRequest request) {
        return ApiResponse.ok(OtpChallengeResponse.from(
                authService.forgotPassword(body.identifier(), ClientInfo.from(request))));
    }

    @PostMapping("/password/reset")
    @Operation(summary = "Set a new password with the reset code. Signs out all sessions.")
    public ApiResponse<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest body) {
        authService.resetPassword(body.challengeId(), body.code(), body.newPassword());
        return ApiResponse.ok(null);
    }
}
