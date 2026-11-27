package com.datingapp.notification;

import com.datingapp.common.api.ApiResponse;
import com.datingapp.common.exception.ApiException;
import com.datingapp.common.exception.ErrorCode;
import com.datingapp.common.security.CurrentUserId;
import com.datingapp.notification.NotificationService.NotificationView;
import com.datingapp.notification.NotificationService.Platform;
import com.datingapp.notification.NotificationService.UnreadCount;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    public record DeviceRequest(@NotBlank @Size(max = 512) String token, @NotNull Platform platform) {
    }

    public record DeviceRemoval(@NotBlank @Size(max = 512) String token) {
    }

    @GetMapping("/notifications")
    @Operation(summary = "My notifications, newest first")
    public ApiResponse<List<NotificationView>> list(@CurrentUserId UUID userId,
                                                    @RequestParam(required = false) Instant before,
                                                    @RequestParam(defaultValue = "30") int limit) {
        return ApiResponse.ok(notifications.list(userId, before, limit));
    }

    @GetMapping("/notifications/unread-count")
    @Operation(summary = "How many notifications are unread")
    public ApiResponse<UnreadCount> unreadCount(@CurrentUserId UUID userId) {
        return ApiResponse.ok(notifications.unreadCount(userId));
    }

    @PostMapping("/notifications/{notificationId}/read")
    @Operation(summary = "Mark one notification read")
    public ApiResponse<Void> markRead(@CurrentUserId UUID userId, @PathVariable UUID notificationId) {
        if (!notifications.markRead(userId, notificationId)) {
            throw new ApiException(ErrorCode.NOT_FOUND);
        }
        return ApiResponse.ok(null);
    }

    @PostMapping("/notifications/read-all")
    @Operation(summary = "Mark all notifications read")
    public ApiResponse<Void> markAllRead(@CurrentUserId UUID userId) {
        notifications.markAllRead(userId);
        return ApiResponse.ok(null);
    }

    @PostMapping("/me/devices")
    @Operation(summary = "Register this device's push token")
    public ApiResponse<Void> registerDevice(@CurrentUserId UUID userId, @Valid @RequestBody DeviceRequest body) {
        notifications.registerDevice(userId, body.token(), body.platform());
        return ApiResponse.ok(null);
    }

    @PostMapping("/me/devices/remove")
    @Operation(summary = "Forget this device's push token (call before signing out)")
    public ApiResponse<Void> removeDevice(@CurrentUserId UUID userId, @Valid @RequestBody DeviceRemoval body) {
        notifications.unregisterDevice(userId, body.token());
        return ApiResponse.ok(null);
    }
}
