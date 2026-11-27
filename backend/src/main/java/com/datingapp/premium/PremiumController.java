package com.datingapp.premium;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.premium.PremiumService.Checkout;
import com.datingapp.premium.PremiumService.MyPremium;
import com.datingapp.premium.PremiumService.Plan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Premium")
public class PremiumController {

    private final PremiumService premium;

    public PremiumController(PremiumService premium) {
        this.premium = premium;
    }

    public record CheckoutRequest(@NotNull UUID planId) {
    }

    @GetMapping("/premium/plans")
    @Operation(summary = "Premium plans on sale")
    public ApiResponse<List<Plan>> plans() {
        return ApiResponse.ok(premium.plans());
    }

    @GetMapping("/me/premium")
    @Operation(summary = "My Premium status, entitlements, and whether purchases are available")
    public ApiResponse<MyPremium> mine(@CurrentUserId UUID userId) {
        return ApiResponse.ok(premium.mine(userId));
    }

    @PostMapping("/premium/checkout")
    @Operation(summary = "Start a purchase: creates a Razorpay order. Premium starts only after payment is confirmed.")
    public ApiResponse<Checkout> checkout(@CurrentUserId UUID userId, @Valid @RequestBody CheckoutRequest body) {
        return ApiResponse.ok(premium.checkout(userId, body.planId()));
    }

    /** Called by Razorpay, not by the app. Public, but rejected unless the signature is valid. */
    @PostMapping("/webhooks/razorpay")
    @Operation(summary = "Razorpay webhook (signature-verified)")
    public ApiResponse<Void> razorpayWebhook(@RequestBody String rawBody,
                                             @RequestHeader(value = "X-Razorpay-Signature", required = false)
                                             String signature) {
        premium.handleRazorpayWebhook(rawBody, signature);
        return ApiResponse.ok(null);
    }
}
